//! Serializable data models shared between the Rust core and the Kotlin app.
//!
//! Every JNI call returns a JSON envelope:
//!   `{"ok": true,  "data": { ... }}`
//!   `{"ok": false, "error": {"code": "...", "message": "..."}}`

use serde::{Deserialize, Serialize};
use std::fmt;

pub type CoreResult<T> = Result<T, CoreError>;

/// Structured error sent back to Kotlin as JSON.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct CoreError {
    pub code: String,
    pub message: String,
}

impl CoreError {
    pub fn new(code: impl Into<String>, message: impl Into<String>) -> Self {
        Self {
            code: code.into(),
            message: message.into(),
        }
    }

    pub fn not_found(path: &str) -> Self {
        Self::new("NOT_FOUND", format!("Path not found: {path}"))
    }

    pub fn permission_denied(path: &str) -> Self {
        Self::new("PERMISSION_DENIED", format!("Permission denied: {path}"))
    }

    pub fn invalid_name(name: &str) -> Self {
        Self::new("INVALID_NAME", format!("Invalid name: {name}"))
    }

    pub fn already_exists(path: &str) -> Self {
        Self::new("ALREADY_EXISTS", format!("Already exists: {path}"))
    }

    pub fn io(context: &str, err: &std::io::Error) -> Self {
        use std::io::ErrorKind as K;
        let code = match err.kind() {
            K::NotFound => "NOT_FOUND",
            K::PermissionDenied => "PERMISSION_DENIED",
            K::AlreadyExists => "ALREADY_EXISTS",
            K::InvalidInput => "INVALID_NAME",
            _ => match err.raw_os_error() {
                Some(13) | Some(1) => "PERMISSION_DENIED", // EACCES / EPERM
                Some(30) => "READ_ONLY",                   // EROFS
                Some(28) => "NO_SPACE",                    // ENOSPC
                Some(18) => "CROSS_DEVICE",                // EXDEV
                _ => "IO_ERROR",
            },
        };
        Self::new(code, format!("{context}: {err}"))
    }
}

impl fmt::Display for CoreError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "[{}] {}", self.code, self.message)
    }
}

impl std::error::Error for CoreError {}

impl From<std::io::Error> for CoreError {
    fn from(err: std::io::Error) -> Self {
        Self::io("I/O error", &err)
    }
}

/// One file or folder shown in a listing / search result.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct FileEntry {
    pub name: String,
    pub path: String,
    #[serde(rename = "isDir")]
    pub is_dir: bool,
    /// Size in bytes (0 for directories).
    pub size: u64,
    /// Last modified time in milliseconds since the Unix epoch.
    #[serde(rename = "modifiedMs")]
    pub modified_ms: i64,
    /// Lower-case extension without the dot ("" for folders and files without one).
    pub extension: String,
    pub hidden: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SortField {
    Name,
    Size,
    Date,
    Type,
}

impl SortField {
    pub fn parse(raw: &str) -> Option<Self> {
        match raw.trim().to_ascii_lowercase().as_str() {
            "name" => Some(Self::Name),
            "size" => Some(Self::Size),
            "date" | "modified" | "time" => Some(Self::Date),
            "type" | "extension" | "ext" => Some(Self::Type),
            _ => None,
        }
    }
}

/// Result of listing one directory.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DirListing {
    pub path: String,
    pub parent: Option<String>,
    pub entries: Vec<FileEntry>,
    #[serde(rename = "totalFiles")]
    pub total_files: usize,
    #[serde(rename = "totalDirs")]
    pub total_dirs: usize,
    #[serde(rename = "totalSize")]
    pub total_size: u64,
    #[serde(rename = "elapsedMs")]
    pub elapsed_ms: f64,
}

/// Result of a recursive live search.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SearchResult {
    pub root: String,
    pub query: String,
    pub items: Vec<FileEntry>,
    pub truncated: bool,
    #[serde(rename = "scannedCount")]
    pub scanned_count: u64,
    #[serde(rename = "elapsedMs")]
    pub elapsed_ms: f64,
}

/// Result of copy / move.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct OpResult {
    pub source: String,
    pub destination: Option<String>,
    pub bytes: u64,
    pub items: u64,
    /// True when a move was done as one atomic rename (same mount) instead of copy + delete.
    pub renamed: bool,
}

/// Result of delete.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DeleteResult {
    pub path: String,
    #[serde(rename = "freedBytes")]
    pub freed_bytes: u64,
    pub removed: u64,
}

/// Recursive size of a single file or folder.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct FolderSize {
    pub path: String,
    pub size: u64,
    pub files: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CategoryStat {
    pub key: String,
    pub label: String,
    pub size: u64,
    pub count: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct FolderStat {
    pub name: String,
    pub path: String,
    pub size: u64,
    #[serde(rename = "fileCount")]
    pub file_count: u64,
}

/// Storage breakdown for a folder: totals, per-category sizes, biggest folders/files.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StorageBreakdown {
    pub path: String,
    #[serde(rename = "totalSize")]
    pub total_size: u64,
    #[serde(rename = "fileCount")]
    pub file_count: u64,
    #[serde(rename = "dirCount")]
    pub dir_count: u64,
    pub categories: Vec<CategoryStat>,
    #[serde(rename = "topFolders")]
    pub top_folders: Vec<FolderStat>,
    #[serde(rename = "largestFiles")]
    pub largest_files: Vec<FileEntry>,
    #[serde(rename = "elapsedMs")]
    pub elapsed_ms: f64,
}

/// JSON envelope returned by every JNI method.
#[derive(Debug, Serialize)]
pub struct Envelope<T: Serialize> {
    pub ok: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub data: Option<T>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub error: Option<CoreError>,
}

impl<T: Serialize> Envelope<T> {
    pub fn ok(data: T) -> Self {
        Self {
            ok: true,
            data: Some(data),
            error: None,
        }
    }

    pub fn to_json(&self) -> String {
        serde_json::to_string(self)
            .unwrap_or_else(|e| error_json(&CoreError::new("SERIALIZE_ERROR", e.to_string())))
    }
}

pub fn error_json(err: &CoreError) -> String {
    let env: Envelope<()> = Envelope {
        ok: false,
        data: None,
        error: Some(err.clone()),
    };
    serde_json::to_string(&env).unwrap_or_else(|_| {
        "{\"ok\":false,\"error\":{\"code\":\"SERIALIZE_ERROR\",\"message\":\"could not encode error\"}}"
            .to_string()
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn envelope_ok_shape() {
        let json = Envelope::ok(FolderSize {
            path: "/x".into(),
            size: 10,
            files: 2,
        })
        .to_json();
        let v: serde_json::Value = serde_json::from_str(&json).unwrap();
        assert_eq!(v["ok"], true);
        assert_eq!(v["data"]["size"], 10);
        assert!(v.get("error").is_none());
    }

    #[test]
    fn envelope_error_shape() {
        let json = error_json(&CoreError::not_found("/missing"));
        let v: serde_json::Value = serde_json::from_str(&json).unwrap();
        assert_eq!(v["ok"], false);
        assert_eq!(v["error"]["code"], "NOT_FOUND");
        assert_eq!(v["error"]["message"], "Path not found: /missing");
        assert!(v.get("data").is_none());
    }

    #[test]
    fn file_entry_uses_camel_case_fields() {
        let e = FileEntry {
            name: "a.txt".into(),
            path: "/a.txt".into(),
            is_dir: false,
            size: 5,
            modified_ms: 123,
            extension: "txt".into(),
            hidden: false,
        };
        let v: serde_json::Value = serde_json::to_value(&e).unwrap();
        assert_eq!(v["isDir"], false);
        assert_eq!(v["modifiedMs"], 123);
        assert_eq!(v["name"], "a.txt");
    }

    #[test]
    fn sort_field_parsing() {
        assert_eq!(SortField::parse("name"), Some(SortField::Name));
        assert_eq!(SortField::parse("SIZE"), Some(SortField::Size));
        assert_eq!(SortField::parse("date"), Some(SortField::Date));
        assert_eq!(SortField::parse("modified"), Some(SortField::Date));
        assert_eq!(SortField::parse("type"), Some(SortField::Type));
        assert_eq!(SortField::parse("bogus"), None);
    }
}
