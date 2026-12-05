use std::{env, fs, path::PathBuf, process::Command};

fn main() {
    // Bundle a worker runtime for the target platform. Native packages work without a system Node installation.
    let target = env::var("TARGET").unwrap();
    let runtime = PathBuf::from("runtime").join(if target.contains("windows") {
        "node.exe"
    } else {
        "node"
    });
    println!("cargo:rerun-if-env-changed=THUIS_NODE_RUNTIME");
    let source = if let Some(path) = env::var_os("THUIS_NODE_RUNTIME") {
        PathBuf::from(path)
    } else {
        assert_eq!(
            env::var("HOST").unwrap(),
            target,
            "Supply THUIS_NODE_RUNTIME when cross-compiling"
        );
        let output = Command::new("node")
            .args(["-p", "process.execPath"])
            .output()
            .expect("Node.js is required");
        assert!(output.status.success());
        PathBuf::from(String::from_utf8(output.stdout).unwrap().trim())
    };
    fs::create_dir_all(runtime.parent().unwrap()).unwrap();
    let mut licenses = vec![source.with_file_name("LICENSE")];
    if let Some(prefix) = source.parent().and_then(|dir| dir.parent()) {
        licenses.push(prefix.join("LICENSE"));
        licenses.push(prefix.join("share/doc/nodejs/LICENSE"));
    }
    licenses.push(PathBuf::from("/usr/share/doc/nodejs/LICENSE"));
    let license = env::var_os("THUIS_NODE_LICENSE").map(PathBuf::from)
        .or_else(|| licenses.into_iter().find(|p| p.is_file()))
        .expect("Set THUIS_NODE_LICENSE to the license accompanying the bundled Node runtime");
    println!("cargo:rerun-if-env-changed=THUIS_NODE_LICENSE");
    fs::copy(license, runtime.with_file_name("NODE-LICENSE")).expect("Could not stage the Node license");
    fs::copy(source, runtime).expect("Could not stage the worker runtime");
    tauri_build::build()
}
