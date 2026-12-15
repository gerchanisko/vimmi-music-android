# Vimmi Music pro Android

Přehrávač YouTube Music bez účtu, reklam a serveru. Kotlin, Jetpack Compose, Media3. Android 8.0 a novější.
Web a stažení: https://gerchanisko.github.io/vimmi-music/ · verze pro iPhone: https://github.com/gerchanisko/vimmi-music-ios

    export JAVA_HOME=/cesta/k/jdk-21
    ./gradlew assembleDebug        # bez vlastního klíče
    ./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk
    ./gradlew testDebugUnitTest    # zkouší i opravdové YouTube Music, obrazovky uloží do app/build/shots

Při nové verzi zvyš `versionCode` v `app/build.gradle.kts`.
Release se podepisuje klíčem ze složky `keystore/` (`vimmi-music.p12` a `keystore.properties` s řádkem `password=`), která v repozitáři není. Zálohuj ji: bez podpisového klíče nejde nainstalovanou appku aktualizovat.

## Licence

GPL-3.0, viz `LICENSE`. Vychází z přehrávače [drift](https://github.com/socatlolmeow/drift) (GPL-3.0), hledání je
přepis jeho `ytmusic.rs`. Písmo Archivo Black je pod SIL Open Font License (`OFL-ArchivoBlack.txt`).

S Googlem ani YouTube nijak nesouvisí.
