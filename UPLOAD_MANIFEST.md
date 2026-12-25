# MangaLens upload manifest

## Include

- Android app sources, manifest, resources, unit tests, and project documentation.
- Gradle build files, version catalog, Gradle wrapper scripts/JAR, and wrapper properties.
- `.github/workflows/build-apk.yml` and the current Japanese MangaOCR implementation/fixes.

## Exclude

- `.gradle/`, `.kotlin/`, `app/build/`, root `build/`, IDE state, and other generated caches.
- `local.properties` (contains a machine-specific SDK path).
- APK/AAB outputs, ONNX model binaries, and keystore/signing files.

## Inventory

- Current scan: 887 files, about 9.6 MB total including generated data.
- Estimated upload after exclusions: about 0.53 MB; no file exceeds 100 MB.
- No APK, ONNX binary, keystore, or obvious credential file was found in the project.
- The local folder has no `.git` directory; this manifest does not create one or perform an upload.
