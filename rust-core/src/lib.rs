//! SwiftFile Rust core.
//!
//! Exposes fast filesystem operations to the Android app through JNI
//! (`Java_com_swiftfile_app_core_RustCore_*`), returning JSON envelopes:
//!   `{"ok": true,  "data": { ... }}`
//!   `{"ok": false, "error": {"code": "...", "message": "..."}}`
//!
//! All pure logic lives in `scanner`, `search` and `ops` so it can be unit
//! tested with plain `cargo test` without an Android device.

pub mod model;
pub mod ops;
pub mod scanner;
pub mod search;
pub mod util;

pub use model::*;

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jstring};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::atomic::{AtomicU64, Ordering as AtomicOrdering};

/// Generation counter polled by recursive searches. `cancelSearch` bumps it,
/// which makes every in-flight search stop at its next check.
static SEARCH_GENERATION: AtomicU64 = AtomicU64::new(0);

// ---------------------------------------------------------------------------
// JNI plumbing helpers
// ---------------------------------------------------------------------------

fn json_string(env: &mut JNIEnv, json: String) -> jstring {
    match env.new_string(json) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

/// Run `f` (catching panics so nothing unwinds across the FFI boundary) and
/// encode its result as an envelope JSON string.
fn finish<T: serde::Serialize, F: FnOnce() -> CoreResult<T>>(env: &mut JNIEnv, f: F) -> jstring {
    let outcome = catch_unwind(AssertUnwindSafe(f));
    let json = match outcome {
        Ok(Ok(value)) => Envelope::ok(value).to_json(),
        Ok(Err(err)) => error_json(&err),
        Err(_) => error_json(&CoreError::new("PANIC", "Internal core error (panic caught)")),
    };
    json_string(env, json)
}

fn read_string(env: &mut JNIEnv, value: &JString) -> CoreResult<String> {
    env.get_string(value)
        .map(|js| js.into())
        .map_err(|e| CoreError::new("JNI_ERROR", e.to_string()))
}

// ---------------------------------------------------------------------------
// JNI exports (class com.swiftfile.app.core.RustCore)
// ---------------------------------------------------------------------------

/// `listDirectory(path: String, sortField: String, ascending: Boolean, showHidden: Boolean)`
#[no_mangle]
pub extern "system" fn Java_com_swiftfile_app_core_RustCore_nativeListDirectory<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
    sort_field: JString<'local>,
    ascending: jboolean,
    show_hidden: jboolean,
) -> jstring {
    let inputs = (|| -> CoreResult<(String, String)> {
        Ok((read_string(&mut env, &path)?, read_string(&mut env, &sort_field)?))
    })();
    match inputs {
        Ok((path, sort_field)) => {
            let parsed = SortField::parse(&sort_field)
                .ok_or_else(|| CoreError::new("INVALID_SORT", format!("Unknown sort mode: {sort_field}")));
            finish(&mut env, move || {
                let field = parsed?;
                scanner::list_directory(&path, field, ascending != 0, show_hidden != 0)
            })
        }
        Err(err) => json_string(&mut env, error_json(&err)),
    }
}

/// `search(root: String, query: String, maxResults: Int, maxDepth: Int, includeHidden: Boolean)`
#[no_mangle]
pub extern "system" fn Java_com_swiftfile_app_core_RustCore_nativeSearch<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    root: JString<'local>,
    query: JString<'local>,
    max_results: jint,
    max_depth: jint,
    include_hidden: jboolean,
) -> jstring {
    let inputs = (|| -> CoreResult<(String, String)> {
        Ok((read_string(&mut env, &root)?, read_string(&mut env, &query)?))
    })();
    match inputs {
        Ok((root, query)) => {
            let opts = search::SearchOptions {
                max_results: if max_results <= 0 {
                    search::DEFAULT_MAX_RESULTS
                } else {
                    max_results as usize
                },
                max_depth: if max_depth <= 0 {
                    search::DEFAULT_MAX_DEPTH
                } else {
                    max_depth as usize
                },
                include_hidden: include_hidden != 0,
            };
            let my_generation = SEARCH_GENERATION.load(AtomicOrdering::SeqCst);
            finish(&mut env, move || {
                search::search(&root, &query, &opts, &SEARCH_GENERATION, my_generation)
            })
        }
        Err(err) => json_string(&mut env, error_json(&err)),
    }
}

/// `cancelSearch()` — asks any in-flight search to stop at the next check.
#[no_mangle]
pub extern "system" fn Java_com_swiftfile_app_core_RustCore_nativeCancelSearch<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
) {
    SEARCH_GENERATION.fetch_add(1, AtomicOrdering::SeqCst);
}

/// `storageBreakdown(path: String)`
#[no_mangle]
pub extern "system" fn Java_com_swiftfile_app_core_RustCore_nativeStorageBreakdown<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> jstring {
    match read_string(&mut env, &path) {
        Ok(path) => finish(&mut env, move || ops::storage_breakdown(&path)),
        Err(err) => json_string(&mut env, error_json(&err)),
    }
}

/// `folderSize(path: String)`
#[no_mangle]
pub extern "system" fn Java_com_swiftfile_app_core_RustCore_nativeFolderSize<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> jstring {
    match read_string(&mut env, &path) {
        Ok(path) => finish(&mut env, move || ops::folder_size(&path)),
        Err(err) => json_string(&mut env, error_json(&err)),
    }
}

/// `getEntry(path: String)`
#[no_mangle]
pub extern "system" fn Java_com_swiftfile_app_core_RustCore_nativeGetEntry<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> jstring {
    match read_string(&mut env, &path) {
        Ok(path) => finish(&mut env, move || scanner::stat_entry(&path)),
        Err(err) => json_string(&mut env, error_json(&err)),
    }
}

/// `createFolder(parent: String, name: String)`
#[no_mangle]
pub extern "system" fn Java_com_swiftfile_app_core_RustCore_nativeCreateFolder<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    parent: JString<'local>,
    name: JString<'local>,
) -> jstring {
    let inputs = (|| -> CoreResult<(String, String)> {
        Ok((read_string(&mut env, &parent)?, read_string(&mut env, &name)?))
    })();
    match inputs {
        Ok((parent, name)) => finish(&mut env, move || ops::create_folder(&parent, &name)),
        Err(err) => json_string(&mut env, error_json(&err)),
    }
}

/// `createFile(parent: String, name: String)`
#[no_mangle]
pub extern "system" fn Java_com_swiftfile_app_core_RustCore_nativeCreateFile<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    parent: JString<'local>,
    name: JString<'local>,
) -> jstring {
    let inputs = (|| -> CoreResult<(String, String)> {
        Ok((read_string(&mut env, &parent)?, read_string(&mut env, &name)?))
    })();
    match inputs {
        Ok((parent, name)) => finish(&mut env, move || ops::create_file(&parent, &name)),
        Err(err) => json_string(&mut env, error_json(&err)),
    }
}

/// `rename(path: String, newName: String)`
#[no_mangle]
pub extern "system" fn Java_com_swiftfile_app_core_RustCore_nativeRename<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
    new_name: JString<'local>,
) -> jstring {
    let inputs = (|| -> CoreResult<(String, String)> {
        Ok((read_string(&mut env, &path)?, read_string(&mut env, &new_name)?))
    })();
    match inputs {
        Ok((path, new_name)) => finish(&mut env, move || ops::rename_entry(&path, &new_name)),
        Err(err) => json_string(&mut env, error_json(&err)),
    }
}

/// `delete(path: String)`
#[no_mangle]
pub extern "system" fn Java_com_swiftfile_app_core_RustCore_nativeDelete<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> jstring {
    match read_string(&mut env, &path) {
        Ok(path) => finish(&mut env, move || ops::delete_entry(&path)),
        Err(err) => json_string(&mut env, error_json(&err)),
    }
}

/// `copy(source: String, destDir: String, overwrite: Boolean)`
#[no_mangle]
pub extern "system" fn Java_com_swiftfile_app_core_RustCore_nativeCopy<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    source: JString<'local>,
    dest_dir: JString<'local>,
    overwrite: jboolean,
) -> jstring {
    let inputs = (|| -> CoreResult<(String, String)> {
        Ok((
            read_string(&mut env, &source)?,
            read_string(&mut env, &dest_dir)?,
        ))
    })();
    match inputs {
        Ok((source, dest_dir)) => {
            finish(&mut env, move || ops::copy_entry(&source, &dest_dir, overwrite != 0))
        }
        Err(err) => json_string(&mut env, error_json(&err)),
    }
}

/// `move(source: String, destDir: String)`
#[no_mangle]
pub extern "system" fn Java_com_swiftfile_app_core_RustCore_nativeMove<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    source: JString<'local>,
    dest_dir: JString<'local>,
) -> jstring {
    let inputs = (|| -> CoreResult<(String, String)> {
        Ok((
            read_string(&mut env, &source)?,
            read_string(&mut env, &dest_dir)?,
        ))
    })();
    match inputs {
        Ok((source, dest_dir)) => finish(&mut env, move || ops::move_entry(&source, &dest_dir)),
        Err(err) => json_string(&mut env, error_json(&err)),
    }
}

// ---------------------------------------------------------------------------
// Small helper for tests: the on-disk name of an export must match Kotlin.
// ---------------------------------------------------------------------------

#[cfg(test)]
mod tests {
    use super::*;
    use crate::util::clean_path;

    #[test]
    fn json_helpers_feed_valid_envelopes() {
        let ok = Envelope::ok(FolderSize {
            path: "/sdcard".into(),
            size: 42,
            files: 1,
        })
        .to_json();
        let v: serde_json::Value = serde_json::from_str(&ok).unwrap();
        assert_eq!(v["ok"], true);
        assert_eq!(v["data"]["files"], 1);

        let err = error_json(&CoreError::new("INVALID_NAME", "bad"));
        let v: serde_json::Value = serde_json::from_str(&err).unwrap();
        assert_eq!(v["ok"], false);
        assert_eq!(v["error"]["code"], "INVALID_NAME");
    }

    #[test]
    fn search_generation_bumps_cancel_older_searches() {
        let before = SEARCH_GENERATION.load(AtomicOrdering::SeqCst);
        SEARCH_GENERATION.fetch_add(1, AtomicOrdering::SeqCst);
        assert_ne!(before, SEARCH_GENERATION.load(AtomicOrdering::SeqCst));
    }

    #[test]
    fn path_helpers_compiled_in() {
        // Ensures the submodules are reachable through the crate root.
        assert_eq!(clean_path("/a/b/"), "/a/b");
    }
}
