//! Small shared helpers: natural sorting, path cleaning, extension parsing, test fixtures.

use crate::model::{FileEntry, SortField};
use std::cmp::Ordering;
use std::time::{Instant, UNIX_EPOCH};

/// Milliseconds since the Unix epoch for a file's modified time (0 when unknown).
pub fn modified_ms(meta: &std::fs::Metadata) -> i64 {
    meta.modified()
        .ok()
        .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

/// Lower-case file extension without the leading dot ("" when there is none).
///
/// `".bashrc"` -> `""`, `"photo.JPG"` -> `"jpg"`, `"archive.tar.gz"` -> `"gz"`,
/// `"name."` -> `""`.
pub fn extension_of(name: &str) -> String {
    match name.rfind('.') {
        Some(idx) if idx > 0 && idx + 1 < name.len() => name[idx + 1..].to_ascii_lowercase(),
        _ => String::new(),
    }
}

/// Split `"report.tar.gz"` into `("report.tar", "gz")`; dotfiles keep their whole
/// name as stem. Used for generating `"name (1).ext"` conflict names.
pub fn split_name(name: &str) -> (&str, &str) {
    match name.rfind('.') {
        Some(idx) if idx > 0 && idx + 1 < name.len() => (&name[..idx], &name[idx + 1..]),
        _ => (name, ""),
    }
}

/// Collapse duplicate and trailing slashes: `"/a//b/"` -> `"/a/b"`, `"/"` stays `"/"`.
pub fn clean_path(input: &str) -> String {
    let trimmed = input.trim();
    if trimmed.is_empty() {
        return String::new();
    }
    let mut out = String::with_capacity(trimmed.len());
    let mut last_slash = false;
    for ch in trimmed.chars() {
        if ch == '/' {
            if !last_slash {
                out.push('/');
            }
            last_slash = true;
        } else {
            out.push(ch);
            last_slash = false;
        }
    }
    if out.len() > 1 && out.ends_with('/') {
        out.pop();
    }
    out
}

/// Natural, case-insensitive comparison: `file2` sorts before `file10`.
pub fn natural_cmp(a: &str, b: &str) -> Ordering {
    let a: Vec<char> = a.chars().collect();
    let b: Vec<char> = b.chars().collect();
    let (mut i, mut j) = (0usize, 0usize);

    while i < a.len() && j < b.len() {
        let ca = a[i];
        let cb = b[j];
        if ca.is_ascii_digit() && cb.is_ascii_digit() {
            let si = i;
            while i < a.len() && a[i].is_ascii_digit() {
                i += 1;
            }
            let sj = j;
            while j < b.len() && b[j].is_ascii_digit() {
                j += 1;
            }
            let na: String = a[si..i].iter().collect();
            let nb: String = b[sj..j].iter().collect();
            let ta = na.trim_start_matches('0');
            let tb = nb.trim_start_matches('0');
            let ord = ta.len().cmp(&tb.len()).then_with(|| ta.cmp(tb));
            if ord != Ordering::Equal {
                return ord;
            }
            // Same numeric value: fewer leading zeros first, for a stable order.
            let ord = na.len().cmp(&nb.len());
            if ord != Ordering::Equal {
                return ord;
            }
        } else {
            let la = ca.to_ascii_lowercase();
            let lb = cb.to_ascii_lowercase();
            if la != lb {
                return la.cmp(&lb);
            }
            i += 1;
            j += 1;
        }
    }

    let ord = (a.len() - i).cmp(&(b.len() - j));
    if ord != Ordering::Equal {
        return ord;
    }
    // Identical ignoring case: deterministic tie-break on the raw characters.
    a.cmp(&b)
}

/// Smart file-list ordering: folders always first, then the chosen field, asc/desc.
pub fn compare_entries(a: &FileEntry, b: &FileEntry, field: SortField, ascending: bool) -> Ordering {
    let dir_ord = b.is_dir.cmp(&a.is_dir);
    if dir_ord != Ordering::Equal {
        return dir_ord;
    }
    let ord = match field {
        SortField::Name => natural_cmp(&a.name, &b.name),
        SortField::Size => a
            .size
            .cmp(&b.size)
            .then_with(|| natural_cmp(&a.name, &b.name)),
        SortField::Date => a
            .modified_ms
            .cmp(&b.modified_ms)
            .then_with(|| natural_cmp(&a.name, &b.name)),
        SortField::Type => a
            .extension
            .cmp(&b.extension)
            .then_with(|| natural_cmp(&a.name, &b.name)),
    };
    if ascending {
        ord
    } else {
        ord.reverse()
    }
}

/// Elapsed milliseconds rounded to 2 decimals, for the `elapsedMs` fields.
pub fn elapsed_ms(started: Instant) -> f64 {
    let ms = started.elapsed().as_secs_f64() * 1000.0;
    (ms * 100.0).round() / 100.0
}

#[cfg(test)]
pub mod test_support {
    use std::path::PathBuf;
    use std::sync::atomic::{AtomicU32, Ordering};

    /// RAII temporary directory removed when the test finishes.
    pub struct TestDir {
        pub path: PathBuf,
    }

    impl TestDir {
        pub fn new(name: &str) -> Self {
            static COUNTER: AtomicU32 = AtomicU32::new(0);
            let n = COUNTER.fetch_add(1, Ordering::SeqCst);
            let path = std::env::temp_dir().join(format!(
                "swiftfile_core_test_{}_{}_{}",
                name,
                std::process::id(),
                n
            ));
            let _ = std::fs::remove_dir_all(&path);
            std::fs::create_dir_all(&path).expect("create test dir");
            Self { path }
        }

        pub fn str(&self) -> String {
            self.path.to_string_lossy().into_owned()
        }

        pub fn join_str(&self, rel: &str) -> String {
            self.path.join(rel).to_string_lossy().into_owned()
        }
    }

    impl Drop for TestDir {
        fn drop(&mut self) {
            let _ = std::fs::remove_dir_all(&self.path);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn natural_sort_orders_numbers_numerically() {
        let mut names = vec!["file10", "file2", "file1", "File3", "apple", "Banana"];
        names.sort_by(|a, b| natural_cmp(a, b));
        assert_eq!(
            names,
            vec!["apple", "Banana", "file1", "file2", "File3", "file10"]
        );
    }

    #[test]
    fn natural_sort_handles_equal_prefixes_and_case() {
        assert_eq!(natural_cmp("abc", "abc"), Ordering::Equal);
        assert_eq!(natural_cmp("abc", "abcd"), Ordering::Less);
        assert_eq!(natural_cmp("a01", "a1"), Ordering::Greater); // fewer leading zeros first
        assert_eq!(natural_cmp("a1b", "a1c"), Ordering::Less);
        assert_eq!(natural_cmp("a", "A"), Ordering::Greater); // raw tie-break, uppercase first
    }

    #[test]
    fn extension_parsing() {
        assert_eq!(extension_of(".bashrc"), "");
        assert_eq!(extension_of("photo.JPG"), "jpg");
        assert_eq!(extension_of("archive.tar.gz"), "gz");
        assert_eq!(extension_of("noext"), "");
        assert_eq!(extension_of("trailing."), "");
        assert_eq!(extension_of("a.b.c"), "c");
    }

    #[test]
    fn split_names() {
        assert_eq!(split_name("report.pdf"), ("report", "pdf"));
        assert_eq!(split_name("report.tar.gz"), ("report.tar", "gz"));
        assert_eq!(split_name(".bashrc"), (".bashrc", ""));
        assert_eq!(split_name("Makefile"), ("Makefile", ""));
    }

    #[test]
    fn cleaning_paths() {
        assert_eq!(clean_path("/a//b/"), "/a/b");
        assert_eq!(clean_path("/"), "/");
        assert_eq!(clean_path("///"), "/");
        assert_eq!(clean_path("/storage/emulated/0/"), "/storage/emulated/0");
        assert_eq!(clean_path("  /x/y  "), "/x/y");
        assert_eq!(clean_path(""), "");
    }

    fn entry(name: &str, is_dir: bool, size: u64, modified_ms: i64, ext: &str) -> FileEntry {
        FileEntry {
            name: name.into(),
            path: format!("/{name}"),
            is_dir,
            size,
            modified_ms,
            extension: ext.into(),
            hidden: name.starts_with('.'),
        }
    }

    #[test]
    fn compare_entries_keeps_dirs_first_and_respects_direction() {
        let mut items = vec![
            entry("b.txt", false, 30, 100, "txt"),
            entry("a_dir", true, 0, 50, ""),
            entry("a.txt", false, 10, 300, "txt"),
            entry("c.jpg", false, 20, 200, "jpg"),
            entry("z_dir", true, 0, 5, ""),
        ];
        items.sort_by(|a, b| compare_entries(a, b, SortField::Name, true));
        let names: Vec<&str> = items.iter().map(|e| e.name.as_str()).collect();
        assert_eq!(names, vec!["a_dir", "z_dir", "a.txt", "b.txt", "c.jpg"]);

        items.sort_by(|a, b| compare_entries(a, b, SortField::Size, false));
        let names: Vec<&str> = items.iter().map(|e| e.name.as_str()).collect();
        assert_eq!(names, vec!["z_dir", "a_dir", "b.txt", "c.jpg", "a.txt"]);

        items.sort_by(|a, b| compare_entries(a, b, SortField::Date, true));
        let files: Vec<&str> = items.iter().filter(|e| !e.is_dir).map(|e| e.name.as_str()).collect();
        assert_eq!(files, vec!["b.txt", "c.jpg", "a.txt"]);

        items.sort_by(|a, b| compare_entries(a, b, SortField::Type, true));
        let files: Vec<&str> = items.iter().filter(|e| !e.is_dir).map(|e| e.name.as_str()).collect();
        assert_eq!(files, vec!["c.jpg", "a.txt", "b.txt"]);
    }
}
