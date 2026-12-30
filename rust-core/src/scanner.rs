//! Fast directory listing and single-entry metadata.

use crate::model::*;
use crate::util::*;
use std::fs;
use std::path::Path;
use std::time::Instant;

/// Build a `FileEntry` from whatever exists at `path`. Returns `None` when the
/// path cannot be stat'ed at all (e.g. a broken symlink on a restricted mount).
pub fn build_entry(path: &Path, name: String) -> Option<FileEntry> {
    let meta = match fs::metadata(path) {
        Ok(m) => m,
        Err(_) => match fs::symlink_metadata(path) {
            Ok(m) => m,
            Err(_) => return None,
        },
    };
    let is_dir = meta.is_dir();
    let extension = if is_dir {
        String::new()
    } else {
        extension_of(&name)
    };
    let hidden = name.starts_with('.');
    Some(FileEntry {
        name,
        path: path.to_string_lossy().into_owned(),
        is_dir,
        size: if is_dir { 0 } else { meta.len() },
        modified_ms: modified_ms(&meta),
        extension,
        hidden,
    })
}

/// Metadata for a single path.
pub fn stat_entry(path: &str) -> CoreResult<FileEntry> {
    let cleaned = clean_path(path);
    if cleaned.is_empty() {
        return Err(CoreError::new("INVALID_PATH", "Path must not be empty"));
    }
    let p = Path::new(&cleaned);
    fs::symlink_metadata(p).map_err(|e| {
        if e.kind() == std::io::ErrorKind::NotFound {
            CoreError::not_found(&cleaned)
        } else {
            CoreError::io("stat", &e)
        }
    })?;
    let name = p
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .unwrap_or_else(|| cleaned.clone());
    build_entry(p, name).ok_or_else(|| CoreError::not_found(&cleaned))
}

/// List one directory, sorted folders-first with natural ordering.
///
/// Hidden entries (leading dot) are skipped unless `show_hidden` is true.
pub fn list_directory(
    path: &str,
    sort_field: SortField,
    ascending: bool,
    show_hidden: bool,
) -> CoreResult<DirListing> {
    let started = Instant::now();
    let cleaned = clean_path(path);
    if cleaned.is_empty() {
        return Err(CoreError::new("INVALID_PATH", "Path must not be empty"));
    }
    let dir_path = Path::new(&cleaned);
    let meta = fs::metadata(dir_path).map_err(|e| match e.kind() {
        std::io::ErrorKind::NotFound => CoreError::not_found(&cleaned),
        std::io::ErrorKind::PermissionDenied => CoreError::permission_denied(&cleaned),
        _ => CoreError::io("open directory", &e),
    })?;
    if !meta.is_dir() {
        return Err(CoreError::new(
            "NOT_A_DIRECTORY",
            format!("Not a directory: {cleaned}"),
        ));
    }
    let reader = fs::read_dir(dir_path).map_err(|e| match e.kind() {
        std::io::ErrorKind::NotFound => CoreError::not_found(&cleaned),
        std::io::ErrorKind::PermissionDenied => CoreError::permission_denied(&cleaned),
        _ => CoreError::io("read directory", &e),
    })?;

    let mut entries: Vec<FileEntry> = Vec::new();
    for item in reader.flatten() {
        let name = item.file_name().to_string_lossy().into_owned();
        if name.is_empty() {
            continue;
        }
        if name.starts_with('.') && !show_hidden {
            continue;
        }
        if let Some(entry) = build_entry(&item.path(), name) {
            entries.push(entry);
        }
    }

    let total_files = entries.iter().filter(|e| !e.is_dir).count();
    let total_dirs = entries.iter().filter(|e| e.is_dir).count();
    let total_size: u64 = entries.iter().filter(|e| !e.is_dir).map(|e| e.size).sum();

    entries.sort_by(|a, b| compare_entries(a, b, sort_field, ascending));

    let parent = dir_path.parent().map(|p| {
        let s = clean_path(&p.to_string_lossy());
        if s.is_empty() {
            "/".to_string()
        } else {
            s
        }
    });

    Ok(DirListing {
        path: cleaned,
        parent,
        entries,
        total_files,
        total_dirs,
        total_size,
        elapsed_ms: elapsed_ms(started),
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::util::test_support::TestDir;
    use std::fs::{self, File};
    use std::io::Write;

    fn write(path: &str, bytes: usize) {
        let mut f = File::create(path).unwrap();
        f.write_all(&vec![b'x'; bytes]).unwrap();
    }

    #[test]
    fn lists_directory_with_folders_first_and_totals() {
        let dir = TestDir::new("list");
        fs::create_dir(dir.path.join("zeta")).unwrap();
        fs::create_dir(dir.path.join("alpha")).unwrap();
        write(&dir.join_str("file10.txt"), 10);
        write(&dir.join_str("file2.txt"), 2);
        write(&dir.join_str("image.JPG"), 5);
        write(&dir.join_str(".secret"), 7);

        let listing = list_directory(&dir.str(), SortField::Name, true, false).unwrap();
        let names: Vec<&str> = listing.entries.iter().map(|e| e.name.as_str()).collect();
        assert_eq!(names, vec!["alpha", "zeta", "file2.txt", "file10.txt", "image.JPG"]);
        assert_eq!(listing.total_dirs, 2);
        assert_eq!(listing.total_files, 3);
        assert_eq!(listing.total_size, 17);
        assert!(!listing.entries.iter().any(|e| e.name == ".secret"));
        assert_eq!(listing.path, dir.str());
        // extension is lower-cased, folders have none
        let image = listing.entries.iter().find(|e| e.name == "image.JPG").unwrap();
        assert_eq!(image.extension, "jpg");
        assert!(image.modified_ms > 0);
        let folder = listing.entries.iter().find(|e| e.name == "alpha").unwrap();
        assert!(folder.is_dir);
        assert_eq!(folder.size, 0);
        assert_eq!(folder.extension, "");
    }

    #[test]
    fn shows_hidden_files_when_requested() {
        let dir = TestDir::new("hidden");
        write(&dir.join_str(".secret"), 1);
        write(&dir.join_str("visible.txt"), 1);

        let listing = list_directory(&dir.str(), SortField::Name, true, true).unwrap();
        assert_eq!(listing.entries.len(), 2);
        let secret = listing.entries.iter().find(|e| e.name == ".secret").unwrap();
        assert!(secret.hidden);
        assert_eq!(secret.extension, "");
    }

    #[test]
    fn sorts_by_size_and_date() {
        let dir = TestDir::new("sorts");
        write(&dir.join_str("small.txt"), 1);
        write(&dir.join_str("big.txt"), 100);
        fs::create_dir(dir.path.join("folder")).unwrap();

        let listing = list_directory(&dir.str(), SortField::Size, false, false).unwrap();
        let names: Vec<&str> = listing.entries.iter().map(|e| e.name.as_str()).collect();
        assert_eq!(names, vec!["folder", "big.txt", "small.txt"]);

        let listing = list_directory(&dir.str(), SortField::Date, true, false).unwrap();
        assert_eq!(listing.entries[0].name, "folder");
        // all three exist, order is stable
        assert_eq!(listing.entries.len(), 3);
    }

    #[test]
    fn parent_and_trailing_slash_are_normalized() {
        let dir = TestDir::new("parent");
        let child = dir.path.join("child");
        fs::create_dir(&child).unwrap();
        let with_slash = format!("{}/", child.to_string_lossy());
        let listing = list_directory(&with_slash, SortField::Name, true, false).unwrap();
        assert_eq!(listing.path, child.to_string_lossy());
        assert_eq!(listing.parent.unwrap(), dir.str());
    }

    #[test]
    fn missing_and_non_directory_errors() {
        let dir = TestDir::new("errors");
        let err = list_directory("/definitely/not/here/12345", SortField::Name, true, false).unwrap_err();
        assert_eq!(err.code, "NOT_FOUND");

        write(&dir.join_str("file.txt"), 1);
        let err = list_directory(&dir.join_str("file.txt"), SortField::Name, true, false).unwrap_err();
        assert_eq!(err.code, "NOT_A_DIRECTORY");

        let err = list_directory("", SortField::Name, true, false).unwrap_err();
        assert_eq!(err.code, "INVALID_PATH");
    }

    #[test]
    fn stat_entry_returns_metadata() {
        let dir = TestDir::new("stat");
        write(&dir.join_str("a.bin"), 42);
        let entry = stat_entry(&dir.join_str("a.bin")).unwrap();
        assert_eq!(entry.name, "a.bin");
        assert_eq!(entry.size, 42);
        assert_eq!(entry.extension, "bin");
        assert!(!entry.is_dir);

        let folder = stat_entry(&dir.str()).unwrap();
        assert!(folder.is_dir);

        let err = stat_entry(&dir.join_str("nope")).unwrap_err();
        assert_eq!(err.code, "NOT_FOUND");
    }
}
