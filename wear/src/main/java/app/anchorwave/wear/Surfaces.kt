package app.anchorwave.wear

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.time.format.DateTimeFormatter

/** The tile and the watch-face slots. They show a number of days and a time, never a name. */
object Surfaces {
    fun refresh(c: Context) {
        runCatching { TileService.getUpdater(c).requestUpdate(DayTile::class.java) }
        runCatching { ComplicationDataSourceUpdateRequester.create(c, ComponentName(c, DayComplication::class.java)).requestUpdateAll() }
        runCatching { ComplicationDataSourceUpdateRequester.create(c, ComponentName(c, NextMeetingComplication::class.java)).requestUpdateAll() }
    }

    fun nextTime(c: Context): String? = WatchStore.upcoming(WatchStore.cached(c)).firstOrNull()?.second?.format(DateTimeFormatter.ofPattern("h:mm"))

    fun open(c: Context): PendingIntent = PendingIntent.getActivity(
        c, 0, Intent(c, WatchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

class DayTile : TileService() {
    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = LayoutElementBuilders.Text.Builder()
        .setText(value)
        .setFontStyle(
            LayoutElementBuilders.FontStyle.Builder().setSize(sp(size)).setColor(argb(color))
                .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL).build(),
        ).build()

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val state = WatchStore.cached(this)
        val days = WatchStore.days(state)
        val next = Surfaces.nextTime(this)
        val column = LayoutElementBuilders.Column.Builder()
            .addContent(text(if (days == null) "ANCHORWAVE" else "DAY", 12f, 0xFF8FA2FF.toInt()))
            .addContent(text(days?.toString() ?: "Open the app", if (days == null) 16f else 46f, 0xFFFFFFFF.toInt(), bold = true))
            .addContent(text(if (next == null) " " else "Next meeting $next", 13f, 0xFFB9BDD6.toInt()))
            .build()
        val launch = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(ActionBuilders.AndroidActivity.Builder().setPackageName(packageName).setClassName(WatchActivity::class.java.name).build())
            .build()
        val box = LayoutElementBuilders.Box.Builder().setWidth(expand()).setHeight(expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(ModifiersBuilders.Clickable.Builder().setId("open").setOnClick(launch).build()).build())
            .addContent(column)
            .build()
        return Futures.immediateFuture(
            TileBuilders.Tile.Builder().setResourcesVersion("1").setFreshnessIntervalMillis(15 * 60 * 1000L)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(box)).build(),
        )
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        Futures.immediateFuture(ResourceBuilders.Resources.Builder().setVersion("1").build())
}

private fun shortText(c: Context, text: String, title: String?, description: String): ComplicationData =
    ShortTextComplicationData.Builder(PlainComplicationText.Builder(text).build(), PlainComplicationText.Builder(description).build())
        .apply { if (title != null) setTitle(PlainComplicationText.Builder(title).build()) }
        .setTapAction(Surfaces.open(c))
        .build()

class DayComplication : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? = if (type == ComplicationType.SHORT_TEXT) shortText(this, "214", "days", "Day count") else null
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.SHORT_TEXT) return null
        val days = WatchStore.days(WatchStore.cached(this))
        return shortText(this, days?.toString() ?: "–", if (days == null) null else "days", "Day count")
    }
}

class NextMeetingComplication : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? = if (type == ComplicationType.SHORT_TEXT) shortText(this, "7:00", "next", "Next meeting") else null
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.SHORT_TEXT) return null
        val next = Surfaces.nextTime(this)
        return shortText(this, next ?: "–", if (next == null) null else "next", "Next meeting")
    }
}
