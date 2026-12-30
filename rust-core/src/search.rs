//! Blazing-fast recursive live search with token AND-matching, fuzzy
//! subsequence fallback, depth control, result limit and a cancellation generation counter.

use crate::model::*;
use crate::scanner::build_entry;
use crate::util::*;
use std::fs;
use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering as AtomicOrdering};
use std::time::Instant;

pub const DEFAULT_MAX_RESULTS: usize = 200;
pub const DEFAULT_MAX_DEPTH: usize = 12;

#[derive(Debug, Clone, Copy)]
pub struct SearchOptions {
    pub max_results: usize,
    pub max_depth: usize,
    pub include_hidden: bool,
}

impl Default for SearchOptions {
    fn default() -> Self {
        Self {
            max_results: DEFAULT_MAX_RESULTS,
            max_depth: DEFAULT_MAX_DEPTH,
            include_hidden: false,
        }
    }
}

/// Recursively search `root` for entries matching every whitespace-separated
/// token of `query` (case-insensitive substring, `*.ext` wildcard, or fuzzy
/// subsequence). Symlinked directories are not descended into (no cycles).
///
/// Cancellation uses a generation counter: the search stops as soon as
/// `generation` no longer equals `my_generation`. Kotlin bumps the shared
/// counter (`cancelSearch`) whenever the query changes or search closes, which
/// stops every older search without resetting anything for the new one.
pub fn search(
    root: &str,
    query: &str,
    opts: &SearchOptions,
    generation: &AtomicU64,
    my_generation: u64,
) -> CoreResult<SearchResult> {
    let started = Instant::now();
    let cleaned_root = clean_path(root);
    if cleaned_root.is_empty() {
        return Err(CoreError::new("INVALID_PATH", "Path must not be empty"));
    }
    let root_path = PathBuf::from(&cleaned_root);
    let meta = fs::metadata(&root_path).map_err(|e| match e.kind() {
        std::io::ErrorKind::NotFound => CoreError::not_found(&cleaned_root),
        std::io::ErrorKind::PermissionDenied => CoreError::permission_denied(&cleaned_root),
        _ => CoreError::io("open search root", &e),
    })?;
    if !meta.is_dir() {
        return Err(CoreError::new(
            "NOT_A_DIRECTORY",
            format!("Not a directory: {cleaned_root}"),
        ));
    }

    let trimmed = query.trim();
    if trimmed.is_empty() {
        return Ok(SearchResult {
            root: cleaned_root,
            query: String::new(),
            items: Vec::new(),
            truncated: false,
            scanned_count: 0,
            elapsed_ms: elapsed_ms(started),
        });
    }

    let tokens = tokenize(trimmed);
    let max_results = opts.max_results.clamp(1, 5_000);
    let max_depth = opts.max_depth.min(64);
    // Keep a little more than needed so scoring can pick the best matches,
    // while still bounding memory on huge trees.
    let collect_cap = max_results.saturating_mul(4).max(1_000);

    let mut scored: Vec<(i32, FileEntry)> = Vec::new();
    let mut scanned: u64 = 0;
    let mut truncated = false;

    let mut stack: Vec<(PathBuf, usize)> = vec![(root_path, 0)];

    'outer: while let Some((dir, depth)) = stack.pop() {
        if generation.load(AtomicOrdering::Relaxed) != my_generation {
            break;
        }
        if depth > max_depth {
            continue;
        }
        let reader = match fs::read_dir(&dir) {
            Ok(r) => r,
            Err(_) => continue,
        };
        let mut children: Vec<(PathBuf, bool, String)> = Vec::new();
        for item in reader.flatten() {
            let name = item.file_name().to_string_lossy().into_owned();
            if name.is_empty() {
                continue;
            }
            if name.starts_with('.') && !opts.include_hidden {
                continue;
            }
            let is_dir = item.file_type().map(|t| t.is_dir()).unwrap_or(false);
            children.push((item.path(), is_dir, name));
        }

        for (path, is_dir, name) in children {
            if generation.load(AtomicOrdering::Relaxed) != my_generation {
                break 'outer;
            }
            scanned += 1;
            if scanned % 256 == 0 && generation.load(AtomicOrdering::Relaxed) != my_generation {
                break 'outer;
            }
            if let Some(score) = match_name(&tokens, &name) {
                if let Some(entry) = build_entry(&path, name.clone()) {
                    scored.push((score, entry));
                    if scored.len() >= collect_cap {
                        truncated = true;
                        break 'outer;
                    }
                }
            }
            if is_dir && depth < max_depth {
                stack.push((path, depth + 1));
            }
        }
    }

    // Best matches first (dirs still win ties via compare_entries), then name.
    scored.sort_by(|a, b| {
        b.0.cmp(&a.0)
            .then_with(|| compare_entries(&a.1, &b.1, SortField::Name, true))
    });
    let mut items: Vec<FileEntry> = scored.into_iter().map(|(_, e)| e).collect();
    if items.len() > max_results {
        items.truncate(max_results);
        truncated = true;
    }

    Ok(SearchResult {
        root: cleaned_root,
        query: trimmed.to_string(),
        items,
        truncated,
        scanned_count: scanned,
        elapsed_ms: elapsed_ms(started),
    })
}

/// Split the query on whitespace and lower-case each token.
pub fn tokenize(query: &str) -> Vec<String> {
    query
        .split_whitespace()
        .map(|t| t.to_lowercase())
        .filter(|t| !t.is_empty())
        .collect()
}

/// All tokens must match the (lower-cased) name; returns the summed score.
pub fn match_name(tokens: &[String], name: &str) -> Option<i32> {
    if tokens.is_empty() {
        return None;
    }
    let lower = name.to_lowercase();
    let mut total = 0i32;
    for token in tokens {
        total += match_token(token, &lower)?;
    }
    Some(total)
}

fn match_token(token: &str, lower_name: &str) -> Option<i32> {
    if let Some(rest) = token.strip_prefix("*.") {
        // wildcard extension search: "*.pdf"
        return if lower_name.ends_with(&format!(".{rest}")) {
            Some(70)
        } else {
            None
        };
    }
    if lower_name == token {
        return Some(110);
    }
    if lower_name.starts_with(token) {
        let penalty = (lower_name.len() as i32 / 4).min(20);
        return Some(100 - penalty);
    }
    if let Some(pos) = lower_name.find(token) {
        let penalty = (pos as i32).min(30);
        return Some(70 - penalty);
    }
    let char_count = token.chars().count();
    if char_count >= 2 && is_subsequence(token, lower_name) {
        return Some(25);
    }
    None
}

fn is_subsequence(needle: &str, haystack: &str) -> bool {
    let mut chars = haystack.chars();
    for nc in needle.chars() {
        let mut found = false;
        for hc in chars.by_ref() {
            if hc == nc {
                found = true;
                break;
            }
        }
        if !found {
            return false;
        }
    }
    true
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

    fn opts() -> SearchOptions {
        SearchOptions::default()
    }

    #[test]
    fn finds_files_recursively_case_insensitive() {
        let dir = TestDir::new("search");
        fs::create_dir_all(dir.path.join("docs/2024")).unwrap();
        fs::create_dir_all(dir.path.join("pics")).unwrap();
        write(&dir.join_str("docs/2024/Report.PDF"), 10);
        write(&dir.join_str("docs/notes.txt"), 1);
        write(&dir.join_str("pics/holiday.jpg"), 1);
        write(&dir.join_str(".hidden_report.txt"), 1);

        let cancel = AtomicU64::new(0);
        let res = search(&dir.str(), "report", &opts(), &cancel, 0).unwrap();
        let names: Vec<&str> = res.items.iter().map(|e| e.name.as_str()).collect();
        assert_eq!(names, vec!["Report.PDF"]); // hidden file excluded by default
        assert!(!res.truncated);
        assert!(res.scanned_count >= 4);

        let res = search(&dir.str(), "REPORT", &opts(), &cancel, 0).unwrap();
        assert_eq!(res.items.len(), 1);

        let mut o = opts();
        o.include_hidden = true;
        let res = search(&dir.str(), "report", &o, &cancel, 0).unwrap();
        assert_eq!(res.items.len(), 2);
    }

    #[test]
    fn wildcard_extension_and_multi_token() {
        let dir = TestDir::new("search_tokens");
        write(&dir.join_str("alpha report.pdf"), 1);
        write(&dir.join_str("beta report.docx"), 1);
        write(&dir.join_str("alpha notes.txt"), 1);

        let cancel = AtomicU64::new(0);
        let res = search(&dir.str(), "*.pdf", &opts(), &cancel, 0).unwrap();
        assert_eq!(res.items.len(), 1);
        assert_eq!(res.items[0].name, "alpha report.pdf");

        let res = search(&dir.str(), "alpha pdf", &opts(), &cancel, 0).unwrap();
        assert_eq!(res.items.len(), 1);
        assert_eq!(res.items[0].name, "alpha report.pdf");
    }

    #[test]
    fn fuzzy_subsequence_matches() {
        let dir = TestDir::new("search_fuzzy");
        write(&dir.join_str("quarterly_report_2024.txt"), 1);
        write(&dir.join_str("unrelated.md"), 1);

        let cancel = AtomicU64::new(0);
        let res = search(&dir.str(), "qrp", &opts(), &cancel, 0).unwrap();
        assert_eq!(res.items.len(), 1);
        assert_eq!(res.items[0].name, "quarterly_report_2024.txt");

        // single-character typos should not produce fuzzy noise
        let res = search(&dir.str(), "z", &opts(), &cancel, 0).unwrap();
        assert!(res.items.is_empty());
    }

    #[test]
    fn respects_max_results_and_reports_truncation() {
        let dir = TestDir::new("search_limit");
        for i in 0..30 {
            write(&dir.join_str(&format!("match_{i:02}.txt")), 1);
        }
        let cancel = AtomicU64::new(0);
        let o = SearchOptions {
            max_results: 5,
            ..opts()
        };
        let res = search(&dir.str(), "match", &o, &cancel, 0).unwrap();
        assert_eq!(res.items.len(), 5);
        assert!(res.truncated);
        // best ranked: exact-number ordering is natural through compare_entries
        assert_eq!(res.items[0].name, "match_00.txt");
    }

    #[test]
    fn respects_max_depth() {
        let dir = TestDir::new("search_depth");
        fs::create_dir_all(dir.path.join("a/b/c")).unwrap();
        write(&dir.join_str("top.txt"), 1);
        write(&dir.join_str("a/one.txt"), 1);
        write(&dir.join_str("a/b/two.txt"), 1);
        write(&dir.join_str("a/b/c/three.txt"), 1);

        let cancel = AtomicU64::new(0);
        let depth0 = SearchOptions {
            max_results: 100,
            max_depth: 0,
            include_hidden: false,
        };
        let res = search(&dir.str(), "*.txt", &depth0, &cancel, 0).unwrap();
        let names: Vec<&str> = res.items.iter().map(|e| e.name.as_str()).collect();
        assert_eq!(names, vec!["top.txt"]);

        let depth1 = SearchOptions { max_depth: 1, ..depth0 };
        let res = search(&dir.str(), "*.txt", &depth1, &cancel, 0).unwrap();
        let names: Vec<&str> = res.items.iter().map(|e| e.name.as_str()).collect();
        assert_eq!(names.len(), 2);
        assert!(names.contains(&"top.txt") && names.contains(&"one.txt"));
    }

    #[test]
    fn cancel_flag_stops_immediately() {
        let dir = TestDir::new("search_cancel");
        write(&dir.join_str("match.txt"), 1);
        let cancel = AtomicU64::new(1);
        let res = search(&dir.str(), "match", &opts(), &cancel, 0).unwrap();
        assert!(res.items.is_empty());
        assert_eq!(res.scanned_count, 0);
    }

    #[test]
    fn empty_query_and_bad_root() {
        let dir = TestDir::new("search_empty");
        let cancel = AtomicU64::new(0);
        let res = search(&dir.str(), "   ", &opts(), &cancel, 0).unwrap();
        assert!(res.items.is_empty());
        assert_eq!(res.scanned_count, 0);

        let err = search("/no/such/path/99999", "x", &opts(), &cancel, 0).unwrap_err();
        assert_eq!(err.code, "NOT_FOUND");
    }

    #[test]
    fn dirs_and_files_are_both_found_and_dirs_rank_first_on_ties() {
        let dir = TestDir::new("search_dirs");
        fs::create_dir(dir.path.join("Project Data")).unwrap();
        write(&dir.join_str("project_data.txt"), 1);

        let cancel = AtomicU64::new(0);
        let res = search(&dir.str(), "project", &opts(), &cancel, 0).unwrap();
        assert_eq!(res.items.len(), 2);
        assert!(res.items[0].is_dir);
        assert_eq!(res.items[0].name, "Project Data");
    }
}
