package com.prism.music.playback

import com.prism.music.R
import com.prism.music.tr
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.compose.ui.graphics.toArgb
import com.prism.music.AppContainer
import com.prism.music.BuildConfig
import com.prism.music.data.artistSongsOnPhone
import com.prism.music.data.innertube.SearchFilter
import com.prism.music.data.openArtist
import com.prism.music.data.model.AlbumItem
import com.prism.music.data.model.ArtistItem
import com.prism.music.data.model.PlaylistItem
import com.prism.music.data.model.Shelf
import com.prism.music.data.model.Song
import com.prism.music.data.model.SongItem
import com.prism.music.data.model.hiRes
import com.prism.music.data.anchorwave.Topics
import com.prism.music.data.podcast.song
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * The browse tree Android Auto (and other media browsers) see:
 * Home · Liked songs · Library · Recently played, plus search.
 */
class MediaTree(private val c: AppContainer) {
    companion object {
        const val ROOT = "root"
        const val HOME = "home"
        const val LIKED = "liked"
        const val LIBRARY = "library"
        const val RECENT = "recent"
        const val DOWNLOADS = "downloads"
        /** Anchorwave's own folders: talks, topics, speakers, podcasts, videos. */
        const val TALKS = "talks"
        const val TOPICS = "topics"
        const val TOPIC = "tp:"
        const val SPEAKERS = "speakers"
        const val TAGS = "tags"
        const val TAG = "tg:"
        const val SPEAKER = "sp:"
        const val PODCASTS = "podcasts"
        const val SHOW = "ps:"
        const val LATEST_EPISODES = "latest-eps"
        const val VIDEOS = "videos"
        const val CONTINUE = "continue"
        const val NEW_HERE = "new-here"
        const val SHORT = "short"
        const val LONG = "long"
        const val ALL_TALKS = "all-talks"
        /** Prism's own mixes (Daily Mixes, the time-of-day mix, Release Radar). */
        const val MADE_FOR_YOU = "foryou"
        const val SHUFFLE = "shuffle:"
        /** "Play as a DJ set" at the top of a list: the list in the order that blends best, mixed (DJ mode). */
        const val DJ = "dj:"
        /** A Prism playlist's folder ("pp:" + its "prism:…" id). */
        const val PRISM_LIST = "pp:"
        /** A holiday mix's folder ("hm:" + its "season:…" id). */
        const val HOLIDAY = "hm:"
        /** Library's Albums and Artists folders. */
        const val ALBUMS = "albums"
        const val ARTISTS = "artists"
        /** Library's "Recent searches" (#556): the phone's own, each a folder ("sq:" + the search) of what it finds. */
        const val RECENT_SEARCHES = "searches"
        const val SEARCHED = "sq:"
        /** How many recent searches the car lists. */
        private const val SEARCHES_SHOWN = 8
        /** How many albums or artists Library's folders list in the car. */
        private const val LIBRARY_EACH = 100
        /** How many of each Home section's items show as tiles in the car. */
        private const val HOME_TILES = 8
        /** The songs a search found, as a folder (a song tapped in the results plays them on from there). */
        private const val SEARCH = "search"
        /** How many of each kind a search lists, and how many searches are kept. */
        private const val SEARCH_EACH = 8
        private const val KEPT_SEARCHES = 4
        private val SEARCH_KINDS = setOf(SearchFilter.SONGS, SearchFilter.ALBUMS, SearchFilter.ARTISTS, SearchFilter.PLAYLISTS)
    }

    /** Every song handed out, so a mediaId coming back can be played. */
    private val songs = ConcurrentHashMap<String, Song>()
    /** Songs per browsed folder, so tapping one song plays the whole list from there. */
    private val folders = ConcurrentHashMap<String, Pair<String, List<Song>>>()
    private var homeShelves: List<Shelf> = emptyList()
    /** Search results by query (lower case), oldest first. */
    private val searches = LinkedHashMap<String, List<MediaItem>>()

    /**
     * A folder. [extras]: how a car shows what's inside it, or the section it sits under ([styled], [grouped]).
     */
    private fun folder(
        id: String, title: String, subtitle: String? = null, art: String? = null, type: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        extras: android.os.Bundle? = null, fallback: String = AUTO_PLAYLIST,
    ) =
        MediaItem.Builder().setMediaId(id).setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(artworkUri(art, fallback))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(type)
                .setExtras(extras)
                .build()
        ).build()

    private fun playable(song: Song, extras: android.os.Bundle? = null): MediaItem {
        songs[song.id] = song
        val item = song.toMediaItem()
        return item.buildUpon().setMediaMetadata(
            // The cover picked for the song or its album (#305) when there is one.
            item.mediaMetadata.buildUpon().setArtworkUri(artworkUri(c.covers.art(song))).setSubtitle(com.prism.music.data.SongVersions.shownOf(song).artistText)
                .apply { if (extras != null) setExtras(extras) }.build()
        ).build()
    }

    /** Settings → Lyrics → Android Auto → "Covers in a grid" (Reddit 1.7: "a home like Spotify's"). */
    private val grid get() = c.settings.current.autoGrid

    /** A folder whose contents show as cover tiles ([androidx.media3.session.MediaConstants]), when the grid's on. */
    private fun styled(browsableGrid: Boolean, playableGrid: Boolean): android.os.Bundle? = if (!grid) null else android.os.Bundle().apply {
        putInt(androidx.media3.session.MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
            if (browsableGrid) androidx.media3.session.MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else androidx.media3.session.MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        putInt(androidx.media3.session.MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
            if (playableGrid) androidx.media3.session.MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else androidx.media3.session.MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
    }

    /** An item listed under a heading ([title]) inside its folder, as Home's sections are. */
    private fun grouped(title: String) = android.os.Bundle().apply {
        putString(androidx.media3.session.MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, title)
    }

    fun root(): MediaItem = folder(ROOT, tr(R.string.app_name))

    /** The root's own hints for the car: lists of songs, folders as cover tiles (when the grid's on). */
    fun rootExtras(): android.os.Bundle? = styled(browsableGrid = true, playableGrid = false)

    fun recentRoot(): MediaItem = folder(CONTINUE, "Continue listening", type = MediaMetadata.MEDIA_TYPE_PLAYLIST)

    private val talks get() = c.anchorwave

    private fun talkSongs(): List<Song> = talks.songs.value

    private fun downloadedTalks(): List<Song> {
        val saved = talks.downloads.saved.value
        val mine = talkSongs().filter { it.id.removePrefix(com.prism.music.data.anchorwave.AnchorwaveTalks.PREFIX) in saved }
        return (mine + c.downloads.completedSongs()).distinctBy { it.id }
    }

    private fun continueTalks(): List<Song> {
        val by = talkSongs().associateBy { it.id }
        val unfinished = c.episodes.inProgress.value.map { it.song.id }
        return (unfinished + c.library.recent.value.map { it.id }).distinct().mapNotNull { by[it] }.take(40)
    }

    private fun speakerCounts(): List<Pair<String, Int>> =
        talkSongs().mapNotNull { it.artists.firstOrNull()?.name?.takeIf { n -> n.isNotBlank() } }.groupingBy { it }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key to it.value }.take(150)

    private fun talkCount(n: Int) = if (n == 1) "1 talk" else "$n talks"

    suspend fun children(parentId: String): List<MediaItem> = when {
        // Four tabs, as cars show a root's first four folders along the top.
        parentId == ROOT -> listOf(
            folder(TALKS, "Talks", type = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            folder(TOPICS, "Topics", type = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, extras = styled(browsableGrid = false, playableGrid = false)),
            folder(DOWNLOADS, tr(R.string.downloads), type = MediaMetadata.MEDIA_TYPE_PLAYLIST, fallback = "ic_auto_downloads"),
            folder(PODCASTS, "Podcasts", type = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        )
        parentId == TALKS -> {
            val all = talkSongs()
            folders[ALL_TALKS] = "All talks" to all
            listOfNotNull(
                if (all.isEmpty()) null else startItem(SHUFFLE, ALL_TALKS, "Play something for me", talkCount(all.size), "ic_auto_shuffle"),
                folder(CONTINUE, "Continue listening", type = MediaMetadata.MEDIA_TYPE_PLAYLIST),
                folder(LIKED, "Favourite talks", art = c.covers.custom("liked"), type = MediaMetadata.MEDIA_TYPE_PLAYLIST, fallback = "ic_auto_liked"),
                folder(NEW_HERE, "New here", type = MediaMetadata.MEDIA_TYPE_PLAYLIST),
                folder(SPEAKERS, "Speakers", type = MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
                folder(TAGS, "Tags", type = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                folder(SHORT, "Short talks", type = MediaMetadata.MEDIA_TYPE_PLAYLIST),
                folder(LONG, "Long talks", type = MediaMetadata.MEDIA_TYPE_PLAYLIST),
                folder(ALL_TALKS, "All talks", type = MediaMetadata.MEDIA_TYPE_PLAYLIST),
                folder(VIDEOS, "Videos (audio only)", type = MediaMetadata.MEDIA_TYPE_PLAYLIST),
            )
        }
        parentId == TOPICS -> com.prism.music.data.anchorwave.PodcastCategories.topicsWithCounts(talks.entries.value, c.rssPodcasts.shows.value, c.app).map { (t, n) ->
            folder(TOPIC + t.id, t.title, talkCount(n), type = MediaMetadata.MEDIA_TYPE_PLAYLIST)
        }
        parentId.startsWith(TOPIC) -> Topics.find(parentId.removePrefix(TOPIC))?.let { t -> talkList(parentId, t.title, Topics.talksIn(t, talks.entries.value, talkSongs()) + com.prism.music.data.anchorwave.PodcastCategories.episodesInTalkTopic(c.app, t, c.rssPodcasts.shows.value)) } ?: emptyList()
        parentId == TAGS -> {
            val counts = c.awTags.counts(talkSongs(), c.rssPodcasts.shows.value)
            c.awTags.data.value?.groups.orEmpty().values.flatten().filter { (counts[it] ?: 0) > 0 }
                .map { t -> folder(TAG + t, t, "${counts[t]} to listen to", type = MediaMetadata.MEDIA_TYPE_PLAYLIST) }
        }
        parentId.startsWith(TAG) -> parentId.removePrefix(TAG).let { t -> talkList(parentId, t, c.awTags.songsWith(t, talkSongs(), c.rssPodcasts.shows.value).take(200)) }
        parentId == SPEAKERS -> speakerCounts().map { (name, n) -> folder(SPEAKER + name, name, talkCount(n), type = MediaMetadata.MEDIA_TYPE_ARTIST) }
        parentId.startsWith(SPEAKER) -> parentId.removePrefix(SPEAKER).let { name ->
            talkList(parentId, name, talkSongs().filter { it.artists.firstOrNull()?.name == name })
        }
        parentId == CONTINUE || parentId == RECENT -> talkList(parentId, "Continue listening", continueTalks(), shuffle = false)
        parentId == LIKED -> talkList(parentId, "Favourite talks", c.library.likedShown.value.filter { com.prism.music.data.anchorwave.AnchorwaveTalks.isTalk(it.id) })
        parentId == NEW_HERE -> talkList(parentId, "New here", Topics.find("start")?.let { Topics.talksIn(it, talks.entries.value, talkSongs()) }.orEmpty(), shuffle = false)
        parentId == SHORT -> talkList(parentId, "Short talks", talkSongs().filter { it.durationSec in 600..2100 }.shuffled(java.util.Random(7)).take(60))
        parentId == LONG -> talkList(parentId, "Long talks", talkSongs().filter { it.durationSec > 3000 }.shuffled(java.util.Random(11)).take(60))
        parentId == ALL_TALKS -> talkList(parentId, "All talks", talkSongs(), shuffle = false)
        parentId == DOWNLOADS -> talkList(parentId, tr(R.string.downloads), downloadedTalks())
        parentId == VIDEOS -> talkList(parentId, "Videos (audio only)", c.videos.items.value.map { it.song() }, shuffle = false)
        parentId == PODCASTS -> {
            val shows = c.rssPodcasts.shows.value
            listOfNotNull(
                if (shows.isEmpty()) null else folder(LATEST_EPISODES, "Latest episodes", type = MediaMetadata.MEDIA_TYPE_PLAYLIST),
            ) + shows.map { sh -> folder(SHOW + sh.id, sh.title, sh.author, sh.image, MediaMetadata.MEDIA_TYPE_PODCAST) }
        }
        parentId == LATEST_EPISODES -> {
            val eps = c.rssPodcasts.shows.value.flatMap { sh -> sh.episodes.take(3).map { it to sh } }
                .sortedByDescending { it.first.publishedAt ?: 0L }.take(30).map { (e, sh) -> e.song(sh) }
            talkList(parentId, "Latest episodes", eps, shuffle = false)
        }
        parentId.startsWith(SHOW) -> c.rssPodcasts.show(parentId.removePrefix(SHOW))?.let { sh ->
            talkList(parentId, sh.title, sh.episodes.take(100).map { it.song(sh) }, shuffle = false)
        } ?: emptyList()
        else -> emptyList()
    }

    /** A list of talks, episodes or videos for the car: an optional "Play something for me" row, then the rows. */
    private fun talkList(id: String, title: String, list: List<Song>, shuffle: Boolean = true): List<MediaItem> {
        folders[id] = title to list
        val top = if (shuffle && list.size > 1) listOf(startItem(SHUFFLE, id, "Play something for me", talkCount(list.size), "ic_auto_shuffle")) else emptyList()
        return top + list.map(::playable)
    }

    /** One of Home's items for the car: a song to play, or an album, playlist or artist to open; [extras] its heading. */
    private fun tile(item: com.prism.music.data.model.BrowseItem, extras: android.os.Bundle?): MediaItem? = when (item) {
        is SongItem -> playable(item.song, extras)
        is AlbumItem -> folder("al:${item.id}", item.title, item.subtitle, item.thumbnail, MediaMetadata.MEDIA_TYPE_ALBUM, extras)
        is PlaylistItem -> folder(mixOrPlaylistId(item), item.title, item.subtitle, c.covers.art(item), MediaMetadata.MEDIA_TYPE_PLAYLIST, extras)
        is ArtistItem -> folder("ar:${item.id}", item.title, item.subtitle, item.thumbnail, MediaMetadata.MEDIA_TYPE_ARTIST, extras)
        else -> null
    }

    /** Library's fixed folders: Liked songs, Downloads, Albums, Artists, and Recent searches when there are any. */
    private fun libraryTop() = listOfNotNull(
        folder(LIKED, tr(R.string.liked_songs), art = c.covers.custom("liked"), type = MediaMetadata.MEDIA_TYPE_PLAYLIST, fallback = "ic_auto_liked"),
        folder(DOWNLOADS, tr(R.string.downloads), type = MediaMetadata.MEDIA_TYPE_PLAYLIST, fallback = "ic_auto_downloads"),
        folder(ALBUMS, tr(R.string.albums), type = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, extras = styled(browsableGrid = true, playableGrid = false)),
        folder(ARTISTS, tr(R.string.artists), type = MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS, extras = styled(browsableGrid = true, playableGrid = false)),
        if (recentSearches().isEmpty()) null
        else folder(RECENT_SEARCHES, tr(R.string.recent_searches), type = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, fallback = "ic_auto_search"),
    )

    /**
     * The searches made on the phone, newest first (#556): none while history is paused (a private session keeps no
     * searches, and shows none of the ones before it either).
     */
    internal fun recentSearches(): List<String> =
        if (com.prism.music.data.HistoryPause.paused(c.settings.current.behavior)) emptyList()
        else com.prism.music.ui.screens.RecentSearches.read(c.app).take(SEARCHES_SHOWN)

    /**
     * Library's playlists as the app's Library lists them, with their folder ids: Prism's own, then (signed out) the
     * YouTube playlists saved on the phone, then the account's; those hidden from Library (L7) left out.
     */
    private fun libraryLists(account: List<com.prism.music.data.model.BrowseItem> = c.library.playlists.value): List<Pair<String, PlaylistItem>> {
        val own = c.prismLibrary.lists.value.map { l -> (PRISM_LIST + l.id) to l.item() }
        val saved = if (c.settings.current.isLoggedIn) emptyList()
            else c.prismLibrary.playlists.value.map { s -> s.item().let { mixOrPlaylistId(it) to it } }
        val yours = account.filterIsInstance<PlaylistItem>().filter { it.id != "LM" }.map { mixOrPlaylistId(it) to it }
        val hidden = c.library.hiddenPlaylists.value
        return (own + saved + yours).filter { (_, it) -> it.id.removePrefix("VL") !in hidden }.distinctBy { it.first }
    }

    /** Library's albums: those saved in Prism, then the account's (as many as a car list holds well). */
    private fun libraryAlbums(): List<com.prism.music.data.model.BrowseItem> =
        (c.prismLibrary.albums.value.map { it.item() } + c.library.albums.value).distinctBy { it.id }.take(LIBRARY_EACH)

    /** Library's artists: the starred ones first, then the account's. */
    private fun libraryArtists(): List<com.prism.music.data.model.BrowseItem> =
        (c.artistPrefs.favorites.value.map { f -> ArtistItem(f.id, f.name, tr(R.string.favorite), f.thumbnail) } + c.library.artists.value)
            .distinctBy { it.id }.take(LIBRARY_EACH)

    /** How many items a car finds in the Library folder [id] now, without going to the network. */
    private fun countOf(id: String): Int = when (id) {
        LIBRARY -> libraryTop().size + libraryLists().size
        ALBUMS -> libraryAlbums().size
        ARTISTS -> libraryArtists().size
        LIKED -> c.library.likedShown.value.size.let { if (it > 1) it + 2 else it }
        TALKS -> 9
        DOWNLOADS -> downloadedTalks().size
        PODCASTS -> c.rssPodcasts.shows.value.size + 1
        else -> 0
    }

    /**
     * The Library folders whose contents changed, each once a change has settled: a car that opened Library or Liked
     * songs before the library had loaded is told to read it again, so it fills in. Only real changes (not the lists as
     * they are when this starts).
     */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    internal fun libraryChanges(settle: Long = 400L): kotlinx.coroutines.flow.Flow<String> {
        fun <T> kotlinx.coroutines.flow.Flow<T>.changes(id: String) =
            distinctUntilChanged().drop(1).debounce(settle).map { id }
        return kotlinx.coroutines.flow.merge(
            combine(
                c.library.playlists, c.prismLibrary.lists, c.prismLibrary.playlists, c.library.hiddenPlaylists,
                c.settings.flow.map { it.isLoggedIn }.distinctUntilChanged(),
            ) { a, b, s, h, signedIn -> listOf(a, b, s, h, signedIn) }.changes(LIBRARY),
            combine(c.library.albums, c.prismLibrary.albums) { a, b -> a to b }.changes(ALBUMS),
            combine(c.library.artists, c.artistPrefs.favorites) { a, b -> a to b }.changes(ARTISTS),
            c.library.likedShown.changes(LIKED),
            talks.songs.changes(TALKS),
            talks.downloads.saved.changes(DOWNLOADS),
            c.rssPodcasts.shows.changes(PODCASTS),
        )
    }

    /** Calls [notify] with each Library folder that changed and its item count, in [scope] (the session's), until it ends. */
    fun watchLibrary(scope: kotlinx.coroutines.CoroutineScope, settle: Long = 400L, notify: (parentId: String, count: Int) -> Unit) =
        scope.launch { libraryChanges(settle).collect { id -> runCatching { notify(id, countOf(id)) } } }

    private fun songList(id: String, title: String, list: List<Song>): List<MediaItem> {
        folders[id] = title to list
        // "Shuffle play" and "Play as a DJ set" rows first, as in the phone app (the car has no buttons of its own for them).
        val top = if (list.size > 1) listOf(
            startItem(SHUFFLE, id, tr(R.string.shuffle_play), com.prism.music.data.model.songCount(list.size), "ic_auto_shuffle"),
            startItem(DJ, id, tr(R.string.play_as_a_dj_set), tr(R.string.in_the_order_that_blends_best), "ic_auto_dj"),
        ) else emptyList()
        return top + list.map(::playable)
    }

    private fun startItem(prefix: String, folderId: String, title: String, subtitle: String, icon: String) = MediaItem.Builder().setMediaId("$prefix$folderId").setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setArtworkUri(artworkUri(null, icon))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()
    ).build()

    /** The songs behind a "Shuffle play" or "Play as a DJ set" row, loading the folder again if it's not to hand. */
    suspend fun shuffleSongs(mediaId: String): Pair<String, List<Song>>? {
        val folderId = mediaId.removePrefix(SHUFFLE).removePrefix(DJ)
        folders[folderId]?.let { return it }
        children(folderId)
        return folders[folderId]
    }

    /**
     * The car's search (its search button, or a spoken search on its screen): what Search's Top results would show, under
     * their headings, after the listener's own playlists and liked songs that match (those show offline too). Kept per
     * query, so a page asked for later (or by another browser) is of that search, not of whichever ran last.
     */
    suspend fun search(query: String): Int = searchItems(query).size

    /** The results of [search] for [query], searching first if it hasn't been. */
    suspend fun searchItems(query: String): List<MediaItem> {
        val key = query.trim().lowercase()
        synchronized(searches) { searches[key] }?.let { return it }
        val (items, complete) = buildSearch(query.trim())
        // A search that couldn't reach Prism Music isn't kept: asked again, it tries again.
        if (complete) synchronized(searches) {
            searches[key] = items
            while (searches.size > KEPT_SEARCHES) searches.remove(searches.keys.first())
        }
        return items
    }

    /** The items, and whether the search finished: talks, speakers, podcast episodes and videos on this phone. */
    private suspend fun buildSearch(query: String): Pair<List<MediaItem>, Boolean> {
        if (query.isEmpty()) return emptyList<MediaItem>() to true
        val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        fun hit(text: String) = text.lowercase().let { t -> words.all { it in t } }
        val foundTalks = talkSongs().filter { hit(it.title + " " + it.artistText) }.take(SEARCH_EACH * 2)
        val speakers = speakerCounts().filter { hit(it.first) }.take(SEARCH_EACH)
        val episodes = c.rssPodcasts.shows.value.flatMap { sh -> sh.episodes.take(60).map { it.song(sh) } }.filter { hit(it.title + " " + it.artistText) }.take(SEARCH_EACH)
        val videos = c.videos.items.value.map { it.song() }.filter { hit(it.title + " " + it.artistText) }.take(SEARCH_EACH)
        val items = speakers.map { (n, k) -> folder(SPEAKER + n, n, talkCount(k), type = MediaMetadata.MEDIA_TYPE_ARTIST, extras = grouped("Speakers")) } +
            foundTalks.map { playable(it, grouped("Talks")) } + episodes.map { playable(it, grouped("Podcast episodes")) } + videos.map { playable(it, grouped("Videos")) }
        val playableFound = (foundTalks + episodes + videos).distinctBy { it.id }
        if (playableFound.isNotEmpty()) folders[SEARCH] = query to playableFound
        return items.distinctBy { it.mediaId } to true
    }

    /** A playlist of the listener's own, for the car: Prism's, then their YouTube library's. */
    private data class OwnList(val folderId: String, val title: String, val subtitle: String?, val art: String?)

    private fun ownPlaylists(): List<OwnList> =
        c.prismLibrary.lists.value.map { l -> l.item().let { OwnList(PRISM_LIST + l.id, l.title, it.subtitle, c.covers.art(it)) } } +
            c.library.playlists.value.filterIsInstance<PlaylistItem>().filter { it.id != "LM" }
                .map { OwnList(mixOrPlaylistId(it), it.title, it.subtitle, c.covers.art(it)) }

    // ------------------------------------------------------------ Voice ("play … on Prism")

    /** What a voice request plays: the songs, where to start, and the queue's title. [radio]: one song, a radio after it. */
    data class VoicePick(val title: String, val songs: List<Song>, val start: Int = 0, val radio: Boolean = false)

    /**
     * What [request] plays ([VoiceSearch]), or null when nothing was found. Network trouble is thrown, so the car can be
     * told it was that rather than "nothing found".
     */
    suspend fun voice(request: VoiceRequest): VoicePick? = when (request) {
        VoiceRequest.Resume -> null
        is VoiceRequest.Liked -> c.library.likedShown.value.filter { com.prism.music.data.anchorwave.AnchorwaveTalks.isTalk(it.id) }.takeIf { it.isNotEmpty() }?.let { VoicePick("Favourite talks", it) }
        is VoiceRequest.Downloads -> downloadedTalks().takeIf { it.isNotEmpty() }?.let { VoicePick(tr(R.string.downloads), it) }
        is VoiceRequest.Playlist -> localPick(request.name)
        is VoiceRequest.Artist -> localPick(request.name)
        is VoiceRequest.Album -> localPick(listOfNotNull(request.title, request.artist).joinToString(" "))
        is VoiceRequest.Song -> localPick(request.text)
        is VoiceRequest.Top -> localPick(request.text)
    }

    /** What a spoken request names, from what's on this phone: a topic, a speaker, a podcast, or the talks whose title has the words. */
    private fun localPick(text: String): VoicePick? {
        val said = text.trim().lowercase()
        if (said.isEmpty()) return null
        val all = talkSongs()
        Topics.all.firstOrNull { said in it.title.lowercase() || it.title.lowercase() in said }?.let { t ->
            Topics.talksIn(t, talks.entries.value, all).takeIf { it.isNotEmpty() }?.let { return VoicePick(t.title, it) }
        }
        speakerCounts().map { it.first }.firstOrNull { said in it.lowercase() || it.lowercase() in said }?.let { n ->
            all.filter { it.artists.firstOrNull()?.name == n }.takeIf { it.isNotEmpty() }?.let { return VoicePick(n, it) }
        }
        c.rssPodcasts.shows.value.firstOrNull { said in it.title.lowercase() || it.title.lowercase() in said }?.let { sh ->
            sh.episodes.take(50).map { it.song(sh) }.takeIf { it.isNotEmpty() }?.let { return VoicePick(sh.title, it) }
        }
        val words = said.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return all.filter { s -> (s.title + " " + s.artistText).lowercase().let { t -> words.all { it in t } } }.take(25)
            .takeIf { it.isNotEmpty() }?.let { VoicePick(text, it) }
    }

    suspend fun item(mediaId: String): MediaItem? = song(mediaId)?.let(::playable)

    /** Turns whatever a controller sent back into a playable song. */
    suspend fun song(mediaId: String, fallback: MediaItem? = null): Song? =
        songs[mediaId] ?: fallback?.toSong() ?: c.db.songs().get(mediaId)?.toSong()
            ?: fallback?.mediaMetadata?.title?.let { Song(mediaId, it.toString()) }

    /** The folder a tapped song was listed in, for playing the rest of it after. */
    fun folderOf(mediaId: String): Pair<String, List<Song>>? =
        if (mediaId.startsWith(SHUFFLE)) null else folders.values.firstOrNull { (_, list) -> list.any { it.id == mediaId } }

    /**
     * A picture for the car, through [ArtworkProvider]. [fallback]: one of Prism's own `ic_auto_` tiles, shown when
     * there's no picture or it can't be had (the car leaves a tile blank, or draws a warning sign, otherwise).
     */
    private fun artworkUri(url: String?, fallback: String? = null): Uri? {
        val u = hiRes(url, 544)
        if (u != null && u.startsWith("android.resource:")) return Uri.parse(u)
        val target = u ?: fallback?.let { ArtworkProvider.RES + it } ?: return null
        val uri = ArtworkProvider.contentUri(target)
        return if (u != null && fallback != null) uri.buildUpon().appendQueryParameter(ArtworkProvider.OR, fallback).build() else uri
    }
}

/** The tile for a playlist, mix or album whose cover is missing. */
private const val AUTO_PLAYLIST = "ic_auto_playlist"

/**
 * Serves cover art to Android Auto, which only loads content:// images for
 * browse lists. Downloads the (Google-hosted) image once and caches it.
 */
class ArtworkProvider : ContentProvider() {
    private val allowedHosts = listOf("googleusercontent.com", "ggpht.com", "ytimg.com", "gstatic.com")
    /**
     * YouTube Music's own mixes in the library (My Supermix, Discover mix, Replay mix…) have their covers drawn by
     * music.youtube.com itself (`/image/mixart?…`): only that path is taken from there.
     */
    private fun youTubeImage(host: String, path: String?) =
        (host == "music.youtube.com" || host == "www.youtube.com") && path?.startsWith("/image/") == true

    override fun onCreate(): Boolean {
        // The old cache kept YouTube's PNGs under a JPEG name and type; this one only holds JPEGs.
        context?.let { ctx -> Thread { File(ctx.cacheDir, "auto_art").deleteRecursively() }.start() }
        return true
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: return null
        val url = runCatching {
            String(Base64.decode(uri.lastPathSegment ?: return null, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
        }.getOrNull() ?: return null
        return runCatching { picture(ctx, url) }.getOrNull()
            ?: uri.getQueryParameter(OR)?.let { runCatching { tile(ctx, it) }.getOrNull() }
    }

    private fun picture(ctx: android.content.Context, url: String): ParcelFileDescriptor? {
        if (url.startsWith(RES)) return tile(ctx, url.removePrefix(RES))
        // A talk's cover: the coloured tile with the speaker's initials, drawn here.
        if (url.startsWith(com.prism.music.data.anchorwave.AnchorwaveTalks.TILE_PREFIX)) return talkTile(ctx, url)
        // A playlist picture the listener chose, kept in the app's own covers folder.
        if (url.startsWith("file:")) {
            val file = File(Uri.parse(url).path ?: return null)
            val covers = File(ctx.filesDir, "covers").canonicalPath
            // ...or a holiday mix's cover, drawn by Prism (1.8.0).
            val holiday = File(ctx.filesDir, "seasonal").canonicalPath
            val path = file.canonicalPath
            // ...or the cover inside a file on the phone (#350), which the scan kept as it found it: a PNG goes out as a JPEG too.
            if (path.startsWith(File(ctx.filesDir, "artwork/local").canonicalPath + File.separator)) {
                if (!file.exists()) return null
                return cached(ctx, "local:$path:${file.lastModified()}:${file.length()}") { file.readBytes() }
            }
            if (!(path.startsWith(covers + File.separator) || path.startsWith(holiday + File.separator)) || !file.exists()) return null
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        // A local song's album art (Library → On this phone), passed on from Android's media store; nothing else there.
        if (url.startsWith(LOCAL_ALBUM_ART)) {
            val id = url.removePrefix(LOCAL_ALBUM_ART).toLongOrNull() ?: return null
            return runCatching { ctx.contentResolver.openFileDescriptor(Uri.parse(LOCAL_ALBUM_ART + id), "r") }.getOrNull()
        }
        val parsed = Uri.parse(url)
        val host = parsed.host ?: return null
        if (!url.startsWith("https://") || (allowedHosts.none { host.endsWith(it) } && !youTubeImage(host, parsed.path))) return null
        val container = runCatching { (ctx.applicationContext as? com.prism.music.PrismApp)?.container }.getOrNull()
        return cached(ctx, url) {
            // A cover already kept on the phone (what the app itself shows, offline too), else from the network.
            container?.artwork?.fileFor(url)?.takeIf { it.exists() }?.readBytes()
                ?: (container?.http ?: okhttp3.OkHttpClient()).newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (r.isSuccessful) r.body.bytes() else null
                }
        }
    }

    private fun talkTile(ctx: android.content.Context, url: String): ParcelFileDescriptor? = cached(ctx, "$url@talk1") {
        val parts = url.removePrefix(com.prism.music.data.anchorwave.AnchorwaveTalks.TILE_PREFIX).split("/")
        val pair = com.prism.music.ui.components.TALK_TILES[(parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, com.prism.music.ui.components.TALK_TILES.lastIndex)]
        val px = TILE_PX
        val bitmap = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.shader = android.graphics.LinearGradient(0f, 0f, px.toFloat(), px.toFloat(), pair.first.toArgb(), pair.second.toArgb(), android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, px.toFloat(), px.toFloat(), paint)
        val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE; textSize = px * 0.34f; typeface = android.graphics.Typeface.DEFAULT_BOLD; textAlign = android.graphics.Paint.Align.CENTER
        }
        canvas.drawText(parts.firstOrNull().orEmpty(), px / 2f, px / 2f - (text.ascent() + text.descent()) / 2f, text)
        java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** One of Prism's own `ic_auto_` tiles, drawn once per version of the app. */
    private fun tile(ctx: android.content.Context, name: String): ParcelFileDescriptor? {
        if (!name.matches(Regex("ic_auto_[a-z_]+"))) return null
        @Suppress("DiscouragedApi")
        val id = ctx.resources.getIdentifier(name, "drawable", ctx.packageName).takeIf { it != 0 } ?: return null
        return cached(ctx, "$RES$name@${BuildConfig.VERSION_CODE}") {
            val d = androidx.core.content.ContextCompat.getDrawable(ctx, id) ?: return@cached null
            val bitmap = android.graphics.Bitmap.createBitmap(TILE_PX, TILE_PX, android.graphics.Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, TILE_PX, TILE_PX)
            d.draw(android.graphics.Canvas(bitmap))
            java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }
    }

    /**
     * The picture for [key] from the cache, else made by [make] and kept as a JPEG. Every picture goes to the car as
     * a JPEG, as [getType] says: YouTube's own mixes and "Liked Music" come as PNGs, and those were left blank.
     */
    private fun cached(ctx: android.content.Context, key: String, make: () -> ByteArray?): ParcelFileDescriptor? {
        val name = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        val dir = File(ctx.cacheDir, "auto_art2").apply { mkdirs() }
        val file = File(dir, "$name.jpg")
        if (!file.exists()) {
            val jpeg = make()?.let(::asJpeg) ?: return null
            val tmp = File(dir, "$name.${Thread.currentThread().id}.tmp")
            tmp.writeBytes(jpeg)
            if (!tmp.renameTo(file)) { tmp.delete(); if (!file.exists()) return null }
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    companion object {
        /** In place of an address: one of Prism's own `ic_auto_` tiles ([MediaTree]'s Downloads, Shuffle play…). */
        const val RES = "res:"
        /** The query parameter naming the tile shown when the picture can't be had. */
        const val OR = "or"
        const val LOCAL_ALBUM_ART = "content://media/external/audio/albumart/"
        private const val TILE_PX = 288

        /** [url] served through this provider (a car can't open the app's own files, nor every web address). */
        fun contentUri(url: String): Uri {
            val encoded = Base64.encodeToString(url.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            return Uri.parse("content://${BuildConfig.APPLICATION_ID}.artwork/$encoded")
        }
    }

    override fun getType(uri: Uri) = "image/jpeg"
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

/**
 * [bytes] as a JPEG: as they are when they already are one, else decoded and drawn on an opaque ground (a tile's
 * rounded corners take the tile's own color, a see-through picture goes on near-black). Null if it isn't a picture.
 */
internal fun asJpeg(bytes: ByteArray): ByteArray? {
    if (bytes.size > 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) return bytes
    val src = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val edge = src.getPixel(src.width / 2, minOf(1, src.height - 1))
    val ground = if (android.graphics.Color.alpha(edge) == 255) edge else 0xFF121212.toInt()
    val out = android.graphics.Bitmap.createBitmap(src.width, src.height, android.graphics.Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(out).apply { drawColor(ground); drawBitmap(src, 0f, 0f, null) }
    return java.io.ByteArrayOutputStream().also { out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
}

/** A playlist's browse folder id; mixes and stations keep their seed song and params for [MediaTree]'s "mix:" folders. */
private fun mixOrPlaylistId(item: PlaylistItem): String =
    if (!item.isMix) "pl:${item.id}"
    else if (item.seedVideoId == null && item.params == null) "mix:${item.id}"
    else "mix:${item.id}|${item.seedVideoId.orEmpty()}|${item.params.orEmpty()}"
