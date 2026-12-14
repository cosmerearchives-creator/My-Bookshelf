# Bookshelf

Android 8+ personal library. Scan an ISBN barcode or enter a title manually.
Tap a cover to edit, move between My shelf and Wishlist, or remove the book.
Search applies to the active collection.

Book details live in WebView local storage. Clearing app data or uninstalling can
erase the library. ISBN queries and cover requests go to Open Library.
Covers depend on edition availability and connectivity.

Build with JDK 17, Android SDK 35 and Gradle 8.9 using `gradle assembleDebug`.

Run `python tests/bookshelf.py` with Playwright and Chromium at /usr/bin/chromium.
The test simulates catalog responses and scanner input. Check camera permission,
barcode recognition, and live metadata on a device.

Bookshelf checks GitHub Releases at startup and offers to download newer APKs.
Android requires installation approval and matching signing certificates.
For stable signing configure ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD,
ANDROID_KEY_ALIAS and ANDROID_KEY_PASSWORD as GitHub Actions secrets.
Without a keystore the workflow publishes a debug build for testing.

## Shelf views and backups

Switch between Covers and Spines on either collection. Generated spines use the
title, author and a darkened dominant cover color, with a stable fallback color
when the cover is unavailable. To replace one, open a book, expand Spine photo,
take or select a picture, adjust the crop and save. Use generated spine removes
that photo when saved. Only the cropped JPEG is stored in the library.

Library backup saves both collections and their spine photos to a JSON file.
Choose a location outside the app and keep it private. Restore replaces both
collections after confirmation. Front covers are looked up again by ISBN.
Photo capacity depends on WebView local storage limits. The photo tests require
Pillow in addition to Playwright.
