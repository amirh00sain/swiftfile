//! File operations: create, rename, delete, copy, move, folder size, storage breakdown.

use crate::model::*;
use crate::scanner::build_entry;
use crate::util::*;
use std::collections::HashMap;
use std::fs::{self, OpenOptions};
use std::io::ErrorKind;
use std::path::{Path, PathBuf};
use std::time::Instant;

const MAX_BREAKDOWN_DEPTH: usize = 32;
const TOP_FOLDER_LIMIT: usize = 12;
const LARGEST_FILE_LIMIT: usize = 10;
/// EXDEV on Linux/Android: rename across filesystems.
const EXDEV: i32 = 18;

fn check_dir(dir: &str) -> CoreResult<PathBuf> {
    let cleaned = clean_path(dir);
    if cleaned.is_empty() {
        return Err(CoreError::new("INVALID_PATH", "Path must not be empty"));
    }
    let p = PathBuf::from(&cleaned);
    match fs::metadata(&p) {
        Ok(m) if m.is_dir() => Ok(p),
        Ok(_) => Err(CoreError::new(
            "NOT_A_DIRECTORY",
            format!("Not a directory: {cleaned}"),
        )),
        Err(e) if e.kind() == ErrorKind::NotFound => Err(CoreError::not_found(&cleaned)),
        Err(e) if e.kind() == ErrorKind::PermissionDenied => {
            Err(CoreError::permission_denied(&cleaned))
        }
        Err(e) => Err(CoreError::io("access directory", &e)),
    }
}

/// Reject names that would escape the target directory or break the filesystem.
pub fn validate_name(name: &str) -> CoreResult<()> {
    if name.trim().is_empty()
        || name == "."
        || name == ".."
        || name.contains('/')
        || name.contains('\0')
    {
        return Err(CoreError::invalid_name(name));
    }
    Ok(())
}

fn path_exists(path: &Path) -> bool {
    fs::symlink_metadata(path).is_ok()
}

/// `dir/name`, or `dir/name (1)`, `dir/name (2)`... when it already exists.
pub fn unique_path(dir: &Path, name: &str) -> PathBuf {
    let first = dir.join(name);
    if !path_exists(&first) {
        return first;
    }
    let (stem, ext) = split_name(name);
    for i in 1..10_000u32 {
        let candidate = if ext.is_empty() {
            format!("{stem} ({i})")
        } else {
            format!("{stem} ({i}).{ext}")
        };
        let p = dir.join(&candidate);
        if !path_exists(&p) {
            return p;
        }
    }
    dir.join(format!("{stem} ({})", std::process::id()))
}

fn entry_for(path: &Path) -> CoreResult<FileEntry> {
    let name = path
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .unwrap_or_else(|| path.to_string_lossy().into_owned());
    build_entry(path, name).ok_or_else(|| CoreError::not_found(&path.to_string_lossy()))
}

fn stat_or_not_found(path: &Path, raw: &str) -> CoreResult<fs::Metadata> {
    fs::symlink_metadata(path).map_err(|e| match e.kind() {
        ErrorKind::NotFound => CoreError::not_found(raw),
        ErrorKind::PermissionDenied => CoreError::permission_denied(raw),
        _ => CoreError::io("stat", &e),
    })
}

// ---------------------------------------------------------------------------
// Create
// ---------------------------------------------------------------------------

pub fn create_folder(parent: &str, name: &str) -> CoreResult<FileEntry> {
    let name = name.trim();
    validate_name(name)?;
    let dir = check_dir(parent)?;
    let target = dir.join(name);
    if path_exists(&target) {
        return Err(CoreError::already_exists(&target.to_string_lossy()));
    }
    fs::create_dir(&target).map_err(|e| CoreError::io("create folder", &e))?;
    entry_for(&target)
}

pub fn create_file(parent: &str, name: &str) -> CoreResult<FileEntry> {
    let name = name.trim();
    validate_name(name)?;
    let dir = check_dir(parent)?;
    let target = dir.join(name);
    if path_exists(&target) {
        return Err(CoreError::already_exists(&target.to_string_lossy()));
    }
    OpenOptions::new()
        .write(true)
        .create_new(true)
        .open(&target)
        .map_err(|e| CoreError::io("create file", &e))?;
    entry_for(&target)
}

// ---------------------------------------------------------------------------
// Rename
// ---------------------------------------------------------------------------

pub fn rename_entry(path: &str, new_name: &str) -> CoreResult<FileEntry> {
    let new_name = new_name.trim();
    validate_name(new_name)?;
    let cleaned = clean_path(path);
    if cleaned.is_empty() {
        return Err(CoreError::new("INVALID_PATH", "Path must not be empty"));
    }
    let src = PathBuf::from(&cleaned);
    stat_or_not_found(&src, &cleaned)?;

    let current_name = src
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .ok_or_else(|| CoreError::new("INVALID_NAME", "Cannot rename the filesystem root"))?;
    if current_name == new_name {
        return entry_for(&src);
    }
    let parent = src
        .parent()
        .ok_or_else(|| CoreError::new("INVALID_NAME", "Cannot rename the filesystem root"))?;
    let dest = parent.join(new_name);
    if path_exists(&dest) {
        return Err(CoreError::already_exists(&dest.to_string_lossy()));
    }
    fs::rename(&src, &dest).map_err(|e| CoreError::io("rename", &e))?;
    entry_for(&dest)
}

// ---------------------------------------------------------------------------
// Delete
// ---------------------------------------------------------------------------

#[derive(Default)]
struct DeleteStats {
    bytes: u64,
    items: u64,
}

fn remove_recursive(path: &Path, meta: &fs::Metadata, stats: &mut DeleteStats) -> CoreResult<()> {
    if meta.is_dir() {
        let reader =
            fs::read_dir(path).map_err(|e| CoreError::io(&format!("read {}", path.display()), &e))?;
        for item in reader {
            let item = item.map_err(|e| CoreError::io("read directory entry", &e))?;
            let child = item.path();
            let child_meta = fs::symlink_metadata(&child)
                .map_err(|e| CoreError::io(&format!("stat {}", child.display()), &e))?;
            remove_recursive(&child, &child_meta, stats)?;
        }
        fs::remove_dir(path).map_err(|e| CoreError::io(&format!("remove {}", path.display()), &e))?;
    } else {
        // Regular file or symlink (only the link itself is removed).
        stats.bytes += meta.len();
        fs::remove_file(path)
            .map_err(|e| CoreError::io(&format!("remove {}", path.display()), &e))?;
    }
    stats.items += 1;
    Ok(())
}

pub fn delete_entry(path: &str) -> CoreResult<DeleteResult> {
    let cleaned = clean_path(path);
    if cleaned.is_empty() {
        return Err(CoreError::new("INVALID_PATH", "Path must not be empty"));
    }
    let p = PathBuf::from(&cleaned);
    if p.parent().is_none() {
        return Err(CoreError::new(
            "REFUSED",
            "Refusing to delete the filesystem root",
        ));
    }
    let meta = stat_or_not_found(&p, &cleaned)?;
    let mut stats = DeleteStats::default();
    remove_recursive(&p, &meta, &mut stats)?;
    Ok(DeleteResult {
        path: cleaned,
        freed_bytes: stats.bytes,
        removed: stats.items,
    })
}

// ---------------------------------------------------------------------------
// Copy
// ---------------------------------------------------------------------------

#[derive(Default)]
struct CopyStats {
    bytes: u64,
    items: u64,
}

fn copy_recursive(
    src: &Path,
    dest: &Path,
    meta: &fs::Metadata,
    stats: &mut CopyStats,
) -> CoreResult<()> {
    let file_type = meta.file_type();
    if file_type.is_symlink() {
        // Recreate the link itself; a dangling link is still copied as a link.
        let target = fs::read_link(src)
            .map_err(|e| CoreError::io(&format!("read link {}", src.display()), &e))?;
        #[cfg(unix)]
        {
            std::os::unix::fs::symlink(&target, dest)
                .map_err(|e| CoreError::io(&format!("copy link {}", src.display()), &e))?;
            stats.items += 1;
            return Ok(());
        }
        #[cfg(not(unix))]
        {
            let _ = (&target, dest);
            return Err(CoreError::new("UNSUPPORTED", "Symlink copy is not supported"));
        }
    }
    if meta.is_dir() {
        fs::create_dir(dest)
            .map_err(|e| CoreError::io(&format!("create folder {}", dest.display()), &e))?;
        stats.items += 1;
        let reader = fs::read_dir(src)
            .map_err(|e| CoreError::io(&format!("read folder {}", src.display()), &e))?;
        for item in reader {
            let item = item.map_err(|e| CoreError::io("read directory entry", &e))?;
            let child_src = item.path();
            let child_meta = fs::symlink_metadata(&child_src)
                .map_err(|e| CoreError::io(&format!("stat {}", child_src.display()), &e))?;
            copy_recursive(&child_src, &dest.join(item.file_name()), &child_meta, stats)?;
        }
    } else {
        fs::copy(src, dest)
            .map_err(|e| CoreError::io(&format!("copy {}", src.display()), &e))?;
        stats.bytes += meta.len();
        stats.items += 1;
    }
    Ok(())
}

fn is_same_or_inside(src: &Path, dest_dir: &Path) -> bool {
    let src_norm = src.canonicalize().unwrap_or_else(|_| src.to_path_buf());
    let dest_norm = dest_dir
        .canonicalize()
        .unwrap_or_else(|_| dest_dir.to_path_buf());
    dest_norm == src_norm || dest_norm.starts_with(&src_norm)
}

/// Copy `source` into `dest_dir` keeping its name. When the name is taken, a
/// `"name (1).ext"` variant is generated unless `overwrite` is true.
pub fn copy_entry(source: &str, dest_dir: &str, overwrite: bool) -> CoreResult<OpResult> {
    let cleaned_src = clean_path(source);
    if cleaned_src.is_empty() {
        return Err(CoreError::new("INVALID_PATH", "Path must not be empty"));
    }
    let src = PathBuf::from(&cleaned_src);
    let src_meta = stat_or_not_found(&src, &cleaned_src)?;
    let dest_root = check_dir(dest_dir)?;
    let name = src
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .ok_or_else(|| CoreError::new("INVALID_NAME", "The filesystem root cannot be copied"))?;

    if src_meta.is_dir() && is_same_or_inside(&src, &dest_root) {
        return Err(CoreError::new(
            "INVALID_TARGET",
            "Cannot copy a folder into itself",
        ));
    }

    let dest = if overwrite {
        let candidate = dest_root.join(&name);
        if candidate == src {
            return Err(CoreError::new(
                "SAME_PATH",
                "Source and destination are the same",
            ));
        }
        if path_exists(&candidate) {
            let old = fs::symlink_metadata(&candidate)
                .map_err(|e| CoreError::io("stat existing destination", &e))?;
            let mut st = DeleteStats::default();
            remove_recursive(&candidate, &old, &mut st)?;
        }
        candidate
    } else {
        unique_path(&dest_root, &name)
    };

    let mut stats = CopyStats::default();
    copy_recursive(&src, &dest, &src_meta, &mut stats)?;
    Ok(OpResult {
        source: cleaned_src,
        destination: Some(dest.to_string_lossy().into_owned()),
        bytes: stats.bytes,
        items: stats.items,
        renamed: false,
    })
}

// ---------------------------------------------------------------------------
// Move
// ---------------------------------------------------------------------------

fn move_via_copy(src: &Path, dest: &Path, src_meta: &fs::Metadata) -> CoreResult<CopyStats> {
    let mut stats = CopyStats::default();
    copy_recursive(src, dest, src_meta, &mut stats)?;
    // Only delete the original once the whole copy succeeded.
    let mut del = DeleteStats::default();
    remove_recursive(src, src_meta, &mut del)?;
    Ok(stats)
}

/// Move `source` into `dest_dir`. Uses one atomic rename on the same mount and
/// falls back to copy + delete across mounts (EXDEV).
pub fn move_entry(source: &str, dest_dir: &str) -> CoreResult<OpResult> {
    let cleaned_src = clean_path(source);
    if cleaned_src.is_empty() {
        return Err(CoreError::new("INVALID_PATH", "Path must not be empty"));
    }
    let src = PathBuf::from(&cleaned_src);
    let src_meta = stat_or_not_found(&src, &cleaned_src)?;
    let dest_root = check_dir(dest_dir)?;
    let name = src
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .ok_or_else(|| CoreError::new("INVALID_NAME", "The filesystem root cannot be moved"))?;

    // Moving into the folder it already lives in is a no-op.
    let src_parent = src.parent().map(|p| p.to_path_buf());
    let dest_norm = dest_root
        .canonicalize()
        .unwrap_or_else(|_| dest_root.clone());
    let src_parent_norm = src_parent
        .as_ref()
        .map(|p| p.canonicalize().unwrap_or_else(|_| p.clone()));
    if src_parent_norm.as_deref() == Some(dest_norm.as_path()) {
        let (bytes, _files, items) = measure_path(&src, &src_meta, 0);
        return Ok(OpResult {
            source: cleaned_src,
            destination: Some(src.to_string_lossy().into_owned()),
            bytes,
            items,
            renamed: true,
        });
    }

    if src_meta.is_dir() && is_same_or_inside(&src, &dest_root) {
        return Err(CoreError::new(
            "INVALID_TARGET",
            "Cannot move a folder into itself",
        ));
    }

    let dest = unique_path(&dest_root, &name);
    match fs::rename(&src, &dest) {
        Ok(()) => {
            let new_meta = fs::symlink_metadata(&dest)
                .map_err(|e| CoreError::io("stat moved entry", &e))?;
            let (bytes, _files, items) = measure_path(&dest, &new_meta, 0);
            Ok(OpResult {
                source: cleaned_src,
                destination: Some(dest.to_string_lossy().into_owned()),
                bytes,
                items,
                renamed: true,
            })
        }
        Err(e) if e.raw_os_error() == Some(EXDEV) || e.kind() == ErrorKind::CrossesDevices => {
            let stats = move_via_copy(&src, &dest, &src_meta)?;
            Ok(OpResult {
                source: cleaned_src,
                destination: Some(dest.to_string_lossy().into_owned()),
                bytes: stats.bytes,
                items: stats.items,
                renamed: false,
            })
        }
        Err(e) => Err(CoreError::io("move", &e)),
    }
}

// ---------------------------------------------------------------------------
// Sizes & storage breakdown
// ---------------------------------------------------------------------------

/// Returns `(bytes, file_count, entry_count)` where `entry_count` also counts folders.
fn measure_path(path: &Path, meta: &fs::Metadata, depth: usize) -> (u64, u64, u64) {
    if depth > 64 || meta.file_type().is_symlink() {
        return (0, 0, 0);
    }
    if meta.is_dir() {
        let mut size = 0u64;
        let mut files = 0u64;
        let mut entries = 1u64; // the folder itself
        if let Ok(reader) = fs::read_dir(path) {
            for item in reader.flatten() {
                let child = item.path();
                if let Ok(m) = fs::symlink_metadata(&child) {
                    let (s, f, e) = measure_path(&child, &m, depth + 1);
                    size += s;
                    files += f;
                    entries += e;
                }
            }
        }
        (size, files, entries)
    } else {
        (meta.len(), 1, 1)
    }
}

/// Recursive total size and file count of a file or folder.
pub fn folder_size(path: &str) -> CoreResult<FolderSize> {
    let cleaned = clean_path(path);
    if cleaned.is_empty() {
        return Err(CoreError::new("INVALID_PATH", "Path must not be empty"));
    }
    let p = PathBuf::from(&cleaned);
    let meta = stat_or_not_found(&p, &cleaned)?;
    let (size, files, _entries) = measure_path(&p, &meta, 0);
    Ok(FolderSize {
        path: cleaned,
        size,
        files,
    })
}

pub fn category_label(key: &str) -> &'static str {
    match key {
        "images" => "Images",
        "videos" => "Videos",
        "audio" => "Audio",
        "documents" => "Documents",
        "archives" => "Archives",
        "apps" => "Apps",
        "code" => "Code",
        _ => "Other",
    }
}

/// Map a lower-case extension to one of the storage-breakdown categories.
pub fn category_for(ext: &str) -> &'static str {
    match ext {
        "jpg" | "jpeg" | "png" | "gif" | "webp" | "bmp" | "heic" | "heif" | "tif" | "tiff"
        | "svg" | "ico" | "avif" | "raw" | "dng" => "images",
        "mp4" | "mkv" | "avi" | "mov" | "3gp" | "webm" | "m4v" | "flv" | "wmv" | "mpg"
        | "mpeg" => "videos",
        "mp3" | "wav" | "flac" | "aac" | "ogg" | "m4a" | "opus" | "wma" | "amr" | "mid"
        | "midi" => "audio",
        "pdf" | "doc" | "docx" | "xls" | "xlsx" | "ppt" | "pptx" | "txt" | "md" | "rtf"
        | "odt" | "ods" | "odp" | "csv" | "epub" | "mobi" => "documents",
        "zip" | "rar" | "7z" | "tar" | "gz" | "bz2" | "xz" | "tgz" | "iso" | "cab" | "lz4"
        | "zst" => "archives",
        "apk" | "apks" | "apkm" | "xapk" | "aab" | "dex" | "so" | "exe" | "msi" => "apps",
        "json" | "xml" | "yaml" | "yml" | "html" | "htm" | "css" | "js" | "ts" | "jsx" | "tsx"
        | "py" | "rs" | "kt" | "java" | "c" | "cpp" | "h" | "hpp" | "sh" | "bat" | "gradle"
        | "properties" | "toml" | "sql" | "ini" => "code",
        _ => "other",
    }
}

#[derive(Default)]
struct BreakdownAcc {
    total_size: u64,
    file_count: u64,
    dir_count: u64,
    categories: HashMap<String, (u64, u64)>,
    top_folders: Vec<FolderStat>,
    largest: Vec<(u64, FileEntry)>,
}

impl BreakdownAcc {
    fn account_file(&mut self, name: &str, path: &Path, meta: &fs::Metadata) {
        let len = meta.len();
        self.file_count += 1;
        self.total_size += len;
        let ext = extension_of(name);
        let key = category_for(&ext).to_string();
        let slot = self.categories.entry(key).or_insert((0, 0));
        slot.0 += len;
        slot.1 += 1;

        let entry = FileEntry {
            name: name.to_string(),
            path: path.to_string_lossy().into_owned(),
            is_dir: false,
            size: len,
            modified_ms: modified_ms(meta),
            extension: ext,
            hidden: name.starts_with('.'),
        };
        self.push_largest(len, entry);
    }

    fn push_largest(&mut self, size: u64, entry: FileEntry) {
        if self.largest.len() < LARGEST_FILE_LIMIT {
            self.largest.push((size, entry));
            self.largest.sort_by(|a, b| b.0.cmp(&a.0));
        } else if let Some(last) = self.largest.last() {
            if size > last.0 {
                self.largest.pop();
                self.largest.push((size, entry));
                self.largest.sort_by(|a, b| b.0.cmp(&a.0));
            }
        }
    }
}

/// Walk `dir` accumulating categories / largest files and returning
/// `(subtree_bytes, subtree_file_count)`.
fn walk_breakdown(
    dir: &Path,
    depth: usize,
    max_depth: usize,
    acc: &mut BreakdownAcc,
) -> (u64, u64) {
    let mut size = 0u64;
    let mut files = 0u64;
    let reader = match fs::read_dir(dir) {
        Ok(r) => r,
        Err(_) => return (0, 0),
    };
    for item in reader.flatten() {
        let path = item.path();
        let name = item.file_name().to_string_lossy().into_owned();
        if name.is_empty() {
            continue;
        }
        let meta = match fs::symlink_metadata(&path) {
            Ok(m) => m,
            Err(_) => continue,
        };
        if meta.file_type().is_symlink() {
            continue;
        }
        if meta.is_dir() {
            acc.dir_count += 1;
            if depth < max_depth {
                let (s, c) = walk_breakdown(&path, depth + 1, max_depth, acc);
                size += s;
                files += c;
            }
        } else {
            let len = meta.len();
            acc.account_file(&name, &path, &meta);
            size += len;
            files += 1;
        }
    }
    (size, files)
}

/// Storage breakdown for a folder: totals, per-category sizes, biggest folders
/// and the largest files. Symlinks are skipped so it always terminates.
pub fn storage_breakdown(path: &str) -> CoreResult<StorageBreakdown> {
    let started = Instant::now();
    let cleaned = clean_path(path);
    if cleaned.is_empty() {
        return Err(CoreError::new("INVALID_PATH", "Path must not be empty"));
    }
    let root = PathBuf::from(&cleaned);
    let meta = stat_or_not_found(&root, &cleaned)?;
    let mut acc = BreakdownAcc::default();

    if meta.is_dir() {
        let reader = fs::read_dir(&root).map_err(|e| match e.kind() {
            ErrorKind::PermissionDenied => CoreError::permission_denied(&cleaned),
            _ => CoreError::io("read directory", &e),
        })?;
        for item in reader.flatten() {
            let name = item.file_name().to_string_lossy().into_owned();
            if name.is_empty() {
                continue;
            }
            let child = item.path();
            let child_meta = match fs::symlink_metadata(&child) {
                Ok(m) => m,
                Err(_) => continue,
            };
            if child_meta.file_type().is_symlink() {
                continue;
            }
            if child_meta.is_dir() {
                acc.dir_count += 1;
                let (size, files) = walk_breakdown(&child, 1, MAX_BREAKDOWN_DEPTH, &mut acc);
                acc.top_folders.push(FolderStat {
                    name,
                    path: child.to_string_lossy().into_owned(),
                    size,
                    file_count: files,
                });
            } else {
                acc.account_file(&name, &child, &child_meta);
            }
        }
        acc.top_folders
            .sort_by(|a, b| b.size.cmp(&a.size).then_with(|| natural_cmp(&a.name, &b.name)));
        acc.top_folders.truncate(TOP_FOLDER_LIMIT);
    } else {
        let name = root
            .file_name()
            .map(|n| n.to_string_lossy().into_owned())
            .unwrap_or_else(|| cleaned.clone());
        acc.account_file(&name, &root, &meta);
    }

    let BreakdownAcc {
        total_size,
        file_count,
        dir_count,
        categories: raw_categories,
        top_folders,
        largest,
    } = acc;

    let mut categories: Vec<CategoryStat> = raw_categories
        .into_iter()
        .filter(|(_, (size, count))| *count > 0 || *size > 0)
        .map(|(key, (size, count))| CategoryStat {
            label: category_label(&key).to_string(),
            key,
            size,
            count,
        })
        .collect();
    categories.sort_by(|a, b| b.size.cmp(&a.size).then_with(|| b.count.cmp(&a.count)));

    let largest_files = largest.into_iter().map(|(_, e)| e).collect();

    Ok(StorageBreakdown {
        path: cleaned,
        total_size,
        file_count,
        dir_count,
        categories,
        top_folders,
        largest_files,
        elapsed_ms: elapsed_ms(started),
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::util::test_support::TestDir;
    use std::fs::File;
    use std::io::Write;

    fn write(path: &str, bytes: usize) {
        let mut f = File::create(path).unwrap();
        f.write_all(&vec![b'x'; bytes]).unwrap();
    }

    #[test]
    fn validate_names_rejects_unsafe_values() {
        assert!(validate_name("report.pdf").is_ok());
        assert!(validate_name("پروژه").is_ok());
        for bad in ["", "   ", ".", "..", "a/b", "a\0b"] {
            assert!(validate_name(bad).is_err(), "should reject {bad:?}");
        }
    }

    #[test]
    fn create_folder_and_file_with_conflict_errors() {
        let dir = TestDir::new("create");
        let folder = create_folder(&dir.str(), "New Folder").unwrap();
        assert!(folder.is_dir);
        assert_eq!(folder.name, "New Folder");
        assert_eq!(
            create_folder(&dir.str(), "New Folder").unwrap_err().code,
            "ALREADY_EXISTS"
        );
        assert_eq!(
            create_folder(&dir.str(), "bad/name").unwrap_err().code,
            "INVALID_NAME"
        );

        let file = create_file(&dir.str(), "notes.txt").unwrap();
        assert!(!file.is_dir);
        assert_eq!(file.size, 0);
        assert_eq!(file.extension, "txt");
        assert_eq!(
            create_file(&dir.str(), "notes.txt").unwrap_err().code,
            "ALREADY_EXISTS"
        );
        assert_eq!(
            create_folder(&dir.join_str("missing"), "x").unwrap_err().code,
            "NOT_FOUND"
        );
    }

    #[test]
    fn rename_file_and_folder() {
        let dir = TestDir::new("rename");
        write(&dir.join_str("old.txt"), 3);
        let renamed = rename_entry(&dir.join_str("old.txt"), "new.txt").unwrap();
        assert_eq!(renamed.name, "new.txt");
        assert!(!dir.path.join("old.txt").exists());
        assert!(dir.path.join("new.txt").exists());

        // same name is a no-op
        let same = rename_entry(&dir.join_str("new.txt"), "new.txt").unwrap();
        assert_eq!(same.name, "new.txt");

        // existing destination is refused
        write(&dir.join_str("other.txt"), 1);
        assert_eq!(
            rename_entry(&dir.join_str("new.txt"), "other.txt")
                .unwrap_err()
                .code,
            "ALREADY_EXISTS"
        );
        assert_eq!(
            rename_entry(&dir.join_str("new.txt"), "").unwrap_err().code,
            "INVALID_NAME"
        );
        assert_eq!(
            rename_entry(&dir.join_str("ghost.txt"), "x.txt")
                .unwrap_err()
                .code,
            "NOT_FOUND"
        );
    }

    #[test]
    fn delete_file_and_recursive_folder() {
        let dir = TestDir::new("delete");
        fs::create_dir_all(dir.path.join("tree/sub")).unwrap();
        write(&dir.join_str("tree/a.txt"), 10);
        write(&dir.join_str("tree/sub/b.txt"), 20);
        write(&dir.join_str("standalone.bin"), 5);

        let res = delete_entry(&dir.join_str("standalone.bin")).unwrap();
        assert_eq!(res.freed_bytes, 5);
        assert_eq!(res.removed, 1);
        assert!(!dir.path.join("standalone.bin").exists());

        let res = delete_entry(&dir.join_str("tree")).unwrap();
        assert_eq!(res.freed_bytes, 30);
        assert_eq!(res.removed, 4); // 2 files + 2 folders
        assert!(!dir.path.join("tree").exists());

        assert_eq!(
            delete_entry(&dir.join_str("ghost")).unwrap_err().code,
            "NOT_FOUND"
        );
        assert_eq!(delete_entry("/").unwrap_err().code, "REFUSED");
    }

    #[test]
    fn unique_path_generates_suffixes() {
        let dir = TestDir::new("unique");
        write(&dir.join_str("photo.jpg"), 1);
        assert_eq!(
            unique_path(&dir.path, "photo.jpg"),
            dir.path.join("photo (1).jpg")
        );
        write(&dir.join_str("photo (1).jpg"), 1);
        assert_eq!(
            unique_path(&dir.path, "photo.jpg"),
            dir.path.join("photo (2).jpg")
        );
        assert_eq!(unique_path(&dir.path, "fresh.jpg"), dir.path.join("fresh.jpg"));

        fs::create_dir(dir.path.join("Folder")).unwrap();
        assert_eq!(
            unique_path(&dir.path, "Folder"),
            dir.path.join("Folder (1)")
        );
    }

    #[test]
    fn copy_file_folder_and_conflict_handling() {
        let dir = TestDir::new("copy");
        write(&dir.join_str("a.txt"), 7);
        fs::create_dir(dir.path.join("src")).unwrap();
        fs::create_dir(dir.path.join("src/nested")).unwrap();
        write(&dir.join_str("src/one.txt"), 3);
        write(&dir.join_str("src/nested/two.txt"), 4);
        fs::create_dir(dir.path.join("dest")).unwrap();
        write(&dir.join_str("dest/a.txt"), 1);

        // conflict -> auto-renamed copy
        let res = copy_entry(&dir.join_str("a.txt"), &dir.join_str("dest"), false).unwrap();
        assert_eq!(
            res.destination.as_deref(),
            Some(dir.join_str("dest/a (1).txt").as_str())
        );
        assert_eq!(res.bytes, 7);
        assert_eq!(res.items, 1);
        assert_eq!(fs::read(dir.path.join("dest/a.txt")).unwrap().len(), 1);
        assert_eq!(fs::read(dir.path.join("dest/a (1).txt")).unwrap().len(), 7);

        // overwrite replaces the original
        let res = copy_entry(&dir.join_str("a.txt"), &dir.join_str("dest"), true).unwrap();
        assert_eq!(
            res.destination.as_deref(),
            Some(dir.join_str("dest/a.txt").as_str())
        );
        assert_eq!(fs::read(dir.path.join("dest/a.txt")).unwrap().len(), 7);

        // recursive folder copy
        let res = copy_entry(&dir.join_str("src"), &dir.join_str("dest"), false).unwrap();
        assert_eq!(res.bytes, 7);
        assert_eq!(res.items, 4); // 2 files + 2 folders
        assert_eq!(
            fs::read(dir.join_str("dest/src/nested/two.txt")).unwrap().len(),
            4
        );

        // copying a folder into itself is refused
        assert_eq!(
            copy_entry(&dir.join_str("src"), &dir.join_str("src/nested"), false)
                .unwrap_err()
                .code,
            "INVALID_TARGET"
        );
        // copying a file onto itself with overwrite is refused
        assert_eq!(
            copy_entry(&dir.join_str("a.txt"), &dir.str(), true)
                .unwrap_err()
                .code,
            "SAME_PATH"
        );
    }

    #[test]
    fn copy_into_same_folder_creates_dashed_copy() {
        let dir = TestDir::new("copy_same");
        write(&dir.join_str("data.bin"), 9);
        let res = copy_entry(&dir.join_str("data.bin"), &dir.str(), false).unwrap();
        assert_eq!(
            res.destination.as_deref(),
            Some(dir.join_str("data (1).bin").as_str())
        );
        assert!(dir.path.join("data.bin").exists());
        assert_eq!(fs::read(dir.join_str("data (1).bin")).unwrap().len(), 9);
    }

    #[test]
    fn move_uses_atomic_rename_and_handles_edge_cases() {
        let dir = TestDir::new("move");
        fs::create_dir(dir.path.join("from")).unwrap();
        fs::create_dir(dir.path.join("to")).unwrap();
        fs::create_dir(dir.path.join("from/sub")).unwrap();
        write(&dir.join_str("from/sub/file.txt"), 12);
        write(&dir.join_str("from/lone.txt"), 3);

        let res = move_entry(&dir.join_str("from/lone.txt"), &dir.join_str("to")).unwrap();
        assert!(res.renamed);
        assert!(!dir.path.join("from/lone.txt").exists());
        assert_eq!(fs::read(dir.join_str("to/lone.txt")).unwrap().len(), 3);

        let res = move_entry(&dir.join_str("from/sub"), &dir.join_str("to")).unwrap();
        assert!(res.renamed);
        assert_eq!(res.bytes, 12);
        assert_eq!(res.items, 2);
        assert!(dir.path.join("to/sub/file.txt").exists());
        assert!(!dir.path.join("from/sub").exists());

        // moving into the same parent is a no-op that succeeds
        let res = move_entry(&dir.join_str("to/lone.txt"), &dir.join_str("to")).unwrap();
        assert_eq!(
            res.destination.as_deref(),
            Some(dir.join_str("to/lone.txt").as_str())
        );
        assert!(dir.path.join("to/lone.txt").exists());

        // conflict -> renamed variant
        write(&dir.join_str("from/lone.txt"), 1);
        let res = move_entry(&dir.join_str("from/lone.txt"), &dir.join_str("to")).unwrap();
        assert_eq!(
            res.destination.as_deref(),
            Some(dir.join_str("to/lone (1).txt").as_str())
        );

        // moving a folder into itself is refused
        fs::create_dir(dir.path.join("from/inner")).unwrap();
        assert_eq!(
            move_entry(&dir.join_str("from"), &dir.join_str("from/inner"))
                .unwrap_err()
                .code,
            "INVALID_TARGET"
        );
    }

    #[test]
    fn move_via_copy_fallback_copies_then_deletes() {
        let dir = TestDir::new("move_copy");
        fs::create_dir(dir.path.join("src")).unwrap();
        fs::create_dir(dir.path.join("src/inner")).unwrap();
        write(&dir.join_str("src/a.txt"), 5);
        write(&dir.join_str("src/inner/b.txt"), 6);

        let src = dir.path.join("src");
        let meta = fs::symlink_metadata(&src).unwrap();
        let dest = dir.path.join("moved");
        let stats = move_via_copy(&src, &dest, &meta).unwrap();
        assert_eq!(stats.bytes, 11);
        assert_eq!(stats.items, 4);
        assert!(!src.exists());
        assert_eq!(fs::read(dir.join_str("moved/inner/b.txt")).unwrap().len(), 6);
    }

    #[test]
    fn folder_size_is_recursive() {
        let dir = TestDir::new("size");
        fs::create_dir(dir.path.join("sub")).unwrap();
        write(&dir.join_str("a.bin"), 4);
        write(&dir.join_str("sub/b.bin"), 6);
        let res = folder_size(&dir.str()).unwrap();
        assert_eq!(res.size, 10);
        assert_eq!(res.files, 2);

        let single = folder_size(&dir.join_str("a.bin")).unwrap();
        assert_eq!(single.size, 4);
        assert_eq!(single.files, 1);
    }

    #[test]
    fn storage_breakdown_reports_categories_folders_and_largest() {
        let dir = TestDir::new("breakdown");
        fs::create_dir(dir.path.join("Photos")).unwrap();
        fs::create_dir(dir.path.join("Docs")).unwrap();
        fs::create_dir(dir.path.join("Docs/deep")).unwrap();
        write(&dir.join_str("Photos/one.jpg"), 100);
        write(&dir.join_str("Photos/two.png"), 50);
        write(&dir.join_str("Docs/readme.pdf"), 70);
        write(&dir.join_str("Docs/deep/big.zip"), 200);
        write(&dir.join_str("root.bin"), 5);
        write(&dir.join_str("notes.txt"), 15);

        let res = storage_breakdown(&dir.str()).unwrap();
        assert_eq!(res.total_size, 440);
        assert_eq!(res.file_count, 6);
        assert_eq!(res.dir_count, 3);

        // categories sorted by size: archives(200), images(150), documents(85), other(5)
        let cats: Vec<(&str, u64, u64)> = res
            .categories
            .iter()
            .map(|c| (c.key.as_str(), c.size, c.count))
            .collect();
        assert_eq!(
            cats,
            vec![
                ("archives", 200, 1),
                ("images", 150, 2),
                ("documents", 85, 2),
                ("other", 5, 1),
            ]
        );
        assert_eq!(res.categories[0].label, "Archives");

        // top folders by size
        let folders: Vec<(&str, u64, u64)> = res
            .top_folders
            .iter()
            .map(|f| (f.name.as_str(), f.size, f.file_count))
            .collect();
        assert_eq!(folders, vec![("Docs", 270, 2), ("Photos", 150, 2)]);

        // largest files descending
        let largest: Vec<(&str, u64)> = res
            .largest_files
            .iter()
            .map(|f| (f.name.as_str(), f.size))
            .collect();
        assert_eq!(
            largest,
            vec![
                ("big.zip", 200),
                ("one.jpg", 100),
                ("readme.pdf", 70),
                ("two.png", 50),
                ("notes.txt", 15),
                ("root.bin", 5),
            ]
        );
    }

    #[test]
    fn storage_breakdown_skips_symlinks_and_handles_single_file() {
        let dir = TestDir::new("breakdown_links");
        write(&dir.join_str("a.txt"), 10);
        #[cfg(unix)]
        {
            let _ = std::os::unix::fs::symlink(dir.path.join("a.txt"), dir.path.join("link.txt"));
            let _ = std::os::unix::fs::symlink(&dir.path, dir.path.join("loop"));
        }
        let res = storage_breakdown(&dir.str()).unwrap();
        assert_eq!(res.file_count, 1);
        assert_eq!(res.total_size, 10);

        let single = storage_breakdown(&dir.join_str("a.txt")).unwrap();
        assert_eq!(single.total_size, 10);
        assert_eq!(single.file_count, 1);

        assert_eq!(
            storage_breakdown(&dir.join_str("nope")).unwrap_err().code,
            "NOT_FOUND"
        );
    }

    #[test]
    fn category_mapping_covers_common_types() {
        assert_eq!(category_for("jpg"), "images");
        assert_eq!(category_for("mp4"), "videos");
        assert_eq!(category_for("mp3"), "audio");
        assert_eq!(category_for("pdf"), "documents");
        assert_eq!(category_for("apk"), "apps");
        assert_eq!(category_for("zip"), "archives");
        assert_eq!(category_for("rs"), "code");
        assert_eq!(category_for(""), "other");
        assert_eq!(category_for("xyz"), "other");
    }
}
