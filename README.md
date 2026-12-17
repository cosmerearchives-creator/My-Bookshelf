# Lark Launcher

Android 8 and newer. Install Lark.apk from Releases and choose Lark in Android's default home app settings. Bookshelf remains separate.

Home shows pinned apps on the system wallpaper. Swipe up to browse the alphabetical list. Hold empty wallpaper to create a named radial menu or enter Move icons. Drag shortcuts and menus freely, then tap empty space to finish. Tap a menu to edit it, or hold for 280 ms and slide up, right, down or left. Release to launch or return to the starting point to cancel. Hold a shortcut to pin, remove, move or hide it. Use the All apps menu to restore hidden apps, change home apps or check for updates. Hiding affects only Lark's display. It does not disable apps or protect them from other users. Only the current Android profile is listed.

Lark checks GitHub Releases at most once every six hours on resume unless manually requested. Downloading and installing both require consent. The launcher verifies package identity, version and signer. No app inventory leaves the device.

Build with Gradle 8.9, JDK 17 and SDK 35 using `gradle assembleRelease`. The workflow validates the unsigned release. Automatic publishing requires LARK_KEYSTORE_BASE64 (base64 PKCS12, alias launcher) and LARK_PASSWORD. The release certificate must match signing.sha256. Without those secrets use the matching private key offline to sign the workflow artifact and publish Lark.apk as v1.0.RUN_NUMBER. Never commit the keystore or password.
