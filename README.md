<div align="center">
  <img src="assets/banner.svg" alt="SwiftFile — a fast, clean Android file manager with a Rust core" width="100%" />
</div>

<br/>

**SwiftFile** is a fast, friendly file manager for Android. Folders open the instant you tap them, search looks through everything below while you type, and everyday chores — renaming, moving, copying, sharing — take only a tap or two. All of it lives inside a calm, modern **Material You** interface that feels right at home on your phone.

Underneath, a small **Rust** engine does the heavy lifting, which is why even big folders feel light and quick.

<div align="center">
  <img src="assets/divider.svg" alt="" width="100%" />
</div>

## ✨ What's inside

<div align="center">
  <img src="assets/features.svg" alt="SwiftFile features: instant browsing, live search, file operations, storage breakdown, Material You design and a small, signed, private app" width="100%" />
</div>

A few extra touches you'll notice as you use it:

- **Sorted your way** — folders always come first, then files by name, size, date or type, in either direction.
- **Hidden files on demand** — one chip shows or hides dot-files whenever you need them.
- **Multi-select and clipboard** — long-press to select, select all, copy or cut, paste, share or delete together.
- **Friendly permissions** — SwiftFile explains what it needs and keeps your files on your device.
- **Dynamic color** — Android 12+ paints the app in your wallpaper's colors; every version gets a carefully matched light and dark theme, and you can pick system, light or dark anytime.
- **Signed releases** — release APKs are built by GitHub Actions and signed for installation.

## 📱 A closer look

<div align="center">
  <img src="assets/showcase.svg" alt="SwiftFile file browser and storage breakdown screens" width="100%" />
</div>

## 🚀 Get started

1. **Download** the signed APK — [SwiftFile v0.1.0](https://github.com/amirh00sain/swiftfile/releases/tag/v0.1.0) (11.6 MB).
2. Install it on a phone running **Android 8.0 or newer** (API 26+).
3. Open the app and allow file access when asked — that's it.

SwiftFile is written in **Kotlin + Jetpack Compose** (Material 3) with a **Rust** core loaded over JNI. If you'd rather build it yourself, run `cargo test` in `rust-core`, then [`scripts/build-rust.sh`](scripts/build-rust.sh) and `./gradlew assembleDebug` — or simply push and let the [Build & Release APK](.github/workflows/build-apk.yml) workflow do it (a `v*` tag publishes a signed release). Please never commit keystores, `keystore.properties` or signing passwords; they are git-ignored for a reason.

## 🔗 Links

- 🐙 GitHub — [@amirh00sain](https://github.com/amirh00sain)
- 📦 Releases — [SwiftFile releases](https://github.com/amirh00sain/swiftfile/releases)

<br/>

<div align="center">
  <img src="assets/footer.svg" alt="SwiftFile — fast to browse. Easy to love." width="100%" />
</div>

<sub align="center">Made with Rust and Kotlin. SwiftFile is an independent project and is not affiliated with Google or the Android brand.</sub>
