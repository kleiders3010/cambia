# Cambia

Convert photos and PDFs on your own phone or computer. Nothing is uploaded: the Android app has **no internet
permission at all**, so it can't send your files anywhere (you can check it in the app's permissions on your phone).

- HEIC (iPhone photos), JPG, PNG, WebP, GIF, BMP and AVIF (Android 12+) to JPG, PNG or WebP
- Several pictures into one PDF (A4, Letter or each picture's own shape), or one PDF per picture
- A PDF's pages to pictures
- Smaller photos (2560 / 1600 / 800 px on the long side) with the quality you choose
- Location, camera and date details are never copied into the new files
- Many files at once; share to Cambia from the gallery, or open files with it
- English and Spanish; Android and Windows

## Why

Online "free file converter" sites see every file uploaded to them, and the FBI warned in March 2025 that some send
back files with malware or scrape them for personal data. Cambia does the same conversions locally.

## How it is built

- `app/shared`: the screens (Compose Multiplatform) and the converter core (`core/`): file types from their first
  bytes, names that never collide, EXIF orientation, and a small PDF writer that puts JPEGs in as they are, so a PDF of
  photos is about the size of the photos.
- `app/android`: Android's own decoders (`ImageDecoder`, HEIC/AVIF included) and `PdfRenderer`. The build fails if any
  merged manifest asks for the network (`checkNoInternet`).
- `app/desktop`: ImageIO with TwelveMonkeys (WebP reading), webp-imageio (WebP writing) and Apache PDFBox. HEIC and
  AVIF can't be opened on Windows yet; the app says so for each such file.

Build: `app/gradlew -p app :desktop:test` (tests), `:android:assembleRelease`, `:desktop:packageMsi`.

## Problems or ideas

In the app: menu, Send feedback (it opens an email draft in your email app; Cambia itself never goes online). If the
app doesn't open at all, open an issue at https://github.com/kleiders3010/cambia/issues or email hello@jurisgames.com.

## License

Apache-2.0. Icons from Google's Material Icons (Apache-2.0). Libraries: Apache-2.0 (PDFBox, webp-imageio, AndroidX,
Compose), BSD-3-Clause (TwelveMonkeys).
