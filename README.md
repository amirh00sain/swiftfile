# SwiftFile 🦀📁

**The fastest, easiest Android file manager powered by a Rust core and a Material 3 (Material You) Jetpack Compose UI.**

SwiftFile pairs a zero-overhead Rust engine (JNI, JSON envelopes) with a strictly **Material Design 3** interface:
dynamic color on Android 12+, tonal fallback palettes for light & dark, M3 type scale & shapes, `SearchBar`, `FilterChip`/`AssistChip`
breadcrumbs, tonal `ListItem` rows, `ExtendedFloatingActionButton`, `ModalBottomSheet`, `AlertDialog`, and `SnackbarHost`.

---

## ✨ Features

| Area | What it does |
| --- | --- |
| ⚡ **Instant directory scan** | Rust `read_dir` + natural sort (dirs first, then name / size / date / type, asc/desc) with live timing (`elapsedMs`) |
| 🔎 **Live recursive search** | Debounced, cancellable, case-insensitive, multi-token AND matching, `*.ext` wildcards, fuzzy subsequence fallback, depth & result limits |
| 🛠️ **File operations** | New folder, new file, rename, delete (recursive with freed-bytes report), copy (auto `name (1).ext`), move (atomic rename with copy+delete fallback across mounts) |
| 📋 **Multi-select + clipboard** | Long-press to select, select all, copy / cut / paste, share via `FileProvider` |
| 📊 **Storage breakdown** | Bottom sheet with total size, per-category bars (Images, Videos, Audio, Documents, Archives, Apps, Code, Other), biggest folders and largest files |
| 👁️ **Hidden files** | Toggle chip + overflow menu |
| 🌙 **Theme** | Dynamic Material You colors (Android 12+), tonal light/dark fallback, system / light / dark switch |
| 🚀 **CI** | GitHub Actions tests the Rust core, builds the `.so` files with `cargo-ndk`, builds a **signed release APK** (when signing secrets are configured) and publishes a GitHub Release on `v*` tags |

## 🏗️ Architecture

```
swiftfile/
├── rust-core/                 # Rust core (cdylib + lib for tests)
│   ├── Cargo.toml             # jni, serde, serde_json — nothing else
│   └── src/
│       ├── lib.rs             # JNI exports: Java_com_swiftfile_app_core_RustCore_*
│       ├── model.rs           # FileEntry, DirListing, SearchResult, StorageBreakdown, CoreError, Envelope
│       ├── scanner.rs         # fast listing, natural sorting, single-entry stat
│       ├── search.rs          # recursive live search (tokens, wildcard, fuzzy, depth, cancel generation)
│       ├── ops.rs             # create/rename/delete/copy/move/size/storage breakdown
│       └── util.rs            # natural_cmp, clean_path, extension parsing (unit-tested)
├── app/
│   └── src/main/
│       ├── AndroidManifest.xml  # MANAGE_EXTERNAL_STORAGE + legacy permissions + FileProvider
│       ├── java/com/swiftfile/app/
│       │   ├── MainActivity.kt        # edge-to-edge Compose host
│       │   ├── core/RustCore.kt       # JNI declarations, typed models, JSON envelope parsing
│       │   └── ui/
│       │       ├── SwiftFileTheme.kt       # Material 3 ColorScheme / Typography / Shapes
│       │       ├── SwiftFileApp.kt         # theme + storage permission onboarding
│       │       ├── FileManagerViewModel.kt # state, navigation, search, selection, clipboard, ops
│       │       ├── FileManagerScreen.kt    # M3 UI (top bar, chips, list, FAB, sheet, dialogs)
│       │       └── FileFormat.kt           # formatting, MIME types, categories, open/share intents
│       └── res/               # strings, themes (light/night), adaptive vector launcher icon, file_paths
├── scripts/build-rust.sh      # one-command local cross-compile with cargo-ndk
└── .github/workflows/build-apk.yml
```

Every JNI call returns a JSON envelope so errors never crash the app:

```json
{ "ok": true,  "data": { ... } }
{ "ok": false, "error": { "code": "PERMISSION_DENIED", "message": "..." } }
```

Kotlin side: `CoreResult.Ok` / `CoreResult.Err(code, message)`.

## 📱 Permissions

- **Android 11+ (API 30+):** `MANAGE_EXTERNAL_STORAGE` (all-files access), requested through the friendly onboarding screen.
- **Android 8–10 (API 26–29):** `READ_EXTERNAL_STORAGE` + `WRITE_EXTERNAL_STORAGE`.
- `FileProvider` (`com.swiftfile.app.fileprovider`) lets other apps open and share files from SwiftFile.

## 🔨 Build

### Option A — GitHub Actions (nothing to install)

Push to `main` (or run **Build & Release APK** manually from the Actions tab).
The workflow runs `cargo test`, cross-compiles `libswiftfile_core.so` for `arm64-v8a`, `armeabi-v7a` and `x86_64`,
then builds the APK.

- **Signed release:** when the repository secrets `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`,
  `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD` are set, it runs `./gradlew assembleRelease`, verifies the
  signature with `apksigner`, uploads the **swiftfile-release-apk** artifact and attaches the signed APK
  (`SwiftFile-v<version>.apk`) to a GitHub Release. Pushing a tag `v<version>` publishes the Release;
  a manual run with the *release* checkbox does the same.
- **Fallback:** without those secrets it builds and uploads the debug APK (**swiftfile-debug-apk** artifact).

### Option B — Locally

Prerequisites: JDK 17, Android SDK (platform 35, build-tools 35), Android NDK, Rust (rustup), `cargo-ndk`.

```bash
# 1. Rust core tests
cd rust-core && cargo test

# 2. Cross-compile the Rust core into app/src/main/jniLibs
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk
./scripts/build-rust.sh

# 3. Build the APK
./gradlew assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk

# 4. Signed release build (optional) — create a git-ignored keystore.properties in the repo root:
#    storeFile=/absolute/path/to/swiftfile-release.jks
#    storePassword=***
#    keyAlias=swiftfile
#    keyPassword=***
#    storeType=PKCS12
#    ...or export SIGNING_KEYSTORE_PATH / SIGNING_STORE_PASSWORD / SIGNING_KEY_ALIAS / SIGNING_KEY_PASSWORD
./gradlew assembleRelease
# -> app/build/outputs/apk/release/app-release.apk
```

> 🔐 **Never commit** keystores (`*.jks`, `*.keystore`, `*.p12`), base64 copies or `keystore.properties` —
> they are listed in `.gitignore`. Keep a private backup of the release keystore and its passwords:
> losing it means future updates can no longer be signed as the same app.

## ✏️ Rename the app

1. `settings.gradle.kts` → `rootProject.name`
2. `app/build.gradle.kts` → `namespace`, `applicationId`
3. Move `app/src/main/java/com/swiftfile/app` → your package and update `package` lines,
   and `AndroidManifest.xml` → `android:name=".MainActivity"`
4. Rename the JNI symbols in `rust-core/src/lib.rs` (`Java_com_swiftfile_app_core_RustCore_*`) to match
   the new package and class name
5. `app/src/main/res/values/strings.xml` → `app_name`

---

## 🇮🇷 خلاصه فارسی

**SwiftFile** یک فایل‌منیجر اندرویدی فوق‌سریع با هسته‌ی **Rust** و رابط کاربری **Kotlin + Jetpack Compose** است که کاملاً از
**متریال دیزاین ۳ (Material You)** پیروی می‌کند: رنگ‌های داینامیک اندروید ۱۲+، تم روشن/تاریک، نوار جستجوی M3، چیپ‌های مسیر (Breadcrumb)،
لیست‌های tonal، دکمه‌های شناور و شیت تجزیه‌ی فضای ذخیره‌سازی.

- لیست‌کردن سریع پوشه‌ها با مرتب‌سازی هوشمند (پوشه‌ها اول، سپس نام/حجم/تاریخ/نوع)
- جستجوی زنده و بازگشتی با قابلیت لغو، وایلدکارد `*.pdf` و تطبیق فازی
- ساخت پوشه/فایل، تغییر نام، حذف، کپی، انتقال (rename اتمیک + fallback بین درایوها)، انتخاب چندگانه و کلیپ‌بورد
- نمایش تجزیه‌ی فضای ذخیره‌سازی بر اساس دسته‌بندی (عکس، ویدیو، صدا، سند، آرشیو، اپ، کد، سایر)
- گردش‌کار GitHub Actions برای تست Rust، ساخت `.so` با `cargo-ndk`، ساخت APK و انتشار **ریلیز امضاشده** روی تگ‌های `v*`

برای ساخت: کافی است در تب Actions ورک‌فلو **Build & Release APK** را اجرا کنید، تگ `v*` را push کنید (مثلاً `v0.1.0`)، یا محلی `./gradlew assembleDebug` / `./gradlew assembleRelease` را پس از اجرای `scripts/build-rust.sh` بزنید.
