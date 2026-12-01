# How Anchorwave is signed

Android only accepts an update to an installed app when the update carries the same signature. Anchorwave's releases are
signed with a private key that lives only in GitHub's Actions secrets (`ANCHORWAVE_KEYSTORE_BASE64`,
`ANCHORWAVE_KEYSTORE_PASSWORD`; the key alias is `anchorwave`). The build stops if they are missing.

Keep a copy of the key file and its password somewhere safe (Drive, or a password manager). If both are lost, nobody can
ever update an installed copy of the app; people would have to uninstall and install a new one.

An earlier test key was published in this repository's history. Copies of the app signed with it can no longer be
updated from here; they have to be uninstalled once and the new one installed.
