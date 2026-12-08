# AndroidCompat

The desktop app runs Aniyomi/Mihon extensions on [Suwayomi](https://github.com/Suwayomi/Suwayomi-Server)'s
`AndroidCompat` (MPL-2.0): JVM stand-ins for the Android classes extensions use. It isn't published to
a Maven repository, so it's built from source at a pinned commit:

    ./build-compat.sh

This clones Suwayomi into `compat/suwayomi` and fills `compat/libs` with AndroidCompat and its runtime
jars. Both folders are git-ignored.

`../src/main/kotlin/xyz/nulldev/androidcompat/webkit/CookieManagerImpl.kt` replaces AndroidCompat's
own copy: `setCookie(url, "")` throws there, while Android ignores it (AnimePahe calls it).
