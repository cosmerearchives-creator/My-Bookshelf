# Lark Launcher

Android 8 and newer. Install Lark.apk from Releases and choose Lark in Android's default home app settings. Bookshelf remains separate.

Hold any home icon to pick it up. Drag it anywhere and release. Drag a regular app to the temporary **Move to All apps** target to unpin it. Hold empty wallpaper to create a named radial menu. Tap a radial icon to edit or remove it. Swipe directly from it in one of four directions and release to launch. Return to the starting point before lifting to cancel.

Swipe up anywhere else on home for the alphabetical app list. Hold a list entry to pin or hide it. Search and the list exclude home shortcuts and radial assignments. Removing the final placement returns that app to the list unless hidden. Restore hidden entries from the All apps menu. Hiding only affects this launcher and does not disable apps. Only the current Android profile is listed.

Lark checks GitHub Releases at most once every six hours on resume unless manually requested. Downloading and installing both require consent. The launcher verifies package identity, version and signer. No app inventory leaves the device.

Build with Gradle 8.9, JDK 17 and SDK 35 using `gradle assembleRelease`. The workflow validates the unsigned release. Automatic publishing requires LARK_KEYSTORE_BASE64 (base64 PKCS12, alias launcher) and LARK_PASSWORD. The release certificate must match signing.sha256. Without those secrets use the matching private key offline to sign the workflow artifact and publish Lark.apk as v1.0.RUN_NUMBER. Never commit the keystore or password.
