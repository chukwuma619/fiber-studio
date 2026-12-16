pub mod amounts;
pub mod assets;
pub mod backup;
pub mod bootnodes;
pub mod cch;
pub mod channel;
pub mod ckb_address;
pub mod ckb_indexer;
pub mod config;
pub mod config_read;
pub mod config_write;
pub mod data_directory;
pub mod features;
pub mod graph_index;
pub mod invoice_display;
pub mod invoices;
pub mod keychain;
pub mod liquidity;
pub mod log_store;
pub mod logs;
pub mod manager;
pub mod migration;
pub mod neighborhood;
pub mod outpoint;
pub mod payment_display;
pub mod peer_connect;
pub mod preflight;
pub mod process;
pub mod provision;
pub mod rebalance;
pub mod relays;
pub mod rpc;
pub mod sent_payments;
pub mod spawn;
pub mod studio;
pub mod version;

pub const FNN_VERSION: &str = "0.10.1";

#[cfg(test)]
pub(crate) fn unique_temp_dir(prefix: &str) -> std::path::PathBuf {
    use std::sync::atomic::{AtomicU64, Ordering};
    use std::time::{SystemTime, UNIX_EPOCH};

    static COUNTER: AtomicU64 = AtomicU64::new(0);
    let nanos = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .expect("time")
        .as_nanos();
    let seq = COUNTER.fetch_add(1, Ordering::Relaxed);
    let pid = std::process::id();
    let dir = std::env::temp_dir().join(format!("{prefix}-{pid}-{nanos}-{seq}"));
    std::fs::create_dir_all(&dir).expect("mkdir");
    dir
}
