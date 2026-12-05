#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]
use serde_json::{json, Value};
use std::sync::mpsc::{self, Sender};
use std::{
    collections::HashMap,
    io::{self, BufRead, BufReader, Write},
    path::PathBuf,
    process::{Child, ChildStdin, Command, Stdio},
    sync::{
        atomic::{AtomicU64, Ordering},
        Arc, Mutex,
    },
    thread,
};
use tauri::{Emitter, Manager};

type Reply = Result<Value, String>;
struct Worker {
    child: Mutex<Child>,
    input: Mutex<ChildStdin>,
    next: AtomicU64,
    pending: Mutex<HashMap<u64, Sender<Reply>>>,
    stopped: Mutex<bool>,
}
impl Worker {
    fn send(&self, value: &Value) -> Result<(), String> {
        let mut input = self.input.lock().unwrap();
        writeln!(input, "{}", value)
            .and_then(|_| input.flush())
            .map_err(|e| e.to_string())
    }
    fn call(&self, method: String, args: Vec<Value>) -> Reply {
        let id = self.next.fetch_add(1, Ordering::Relaxed);
        let (tx, rx) = mpsc::channel();
        {
            let stopped = self.stopped.lock().unwrap();
            if *stopped {
                return Err("Het installatieproces is afgesloten. Open Thuis opnieuw.".into());
            }
            self.pending.lock().unwrap().insert(id, tx);
        }
        if let Err(e) = self.send(&json!({"id":id,"method":method,"args":args})) {
            self.pending.lock().unwrap().remove(&id);
            return Err(e);
        }
        rx.recv()
            .map_err(|_| "Het installatieproces is afgesloten.".to_owned())?
    }
    fn start(app: &tauri::AppHandle) -> io::Result<Arc<Self>> {
        let resources = app.path().resource_dir().map_err(io::Error::other)?;
        let metadata = resources.join("backend").join("src").join("worker.cjs");
        if !metadata.is_file() {
            return Err(io::Error::other(format!(
                "Installatiebestanden ontbreken in {}",
                resources.display()
            )));
        }
        let config = app
            .path()
            .config_dir()
            .map_err(io::Error::other)?
            .join("thuis-desktop");
        let node = resources
            .join("runtime")
            .join(if cfg!(windows) { "node.exe" } else { "node" });
        let languages: Vec<_> = ["LC_ALL", "LC_MESSAGES", "LANGUAGE", "LANG"]
            .iter()
            .filter_map(|key| std::env::var(key).ok())
            .flat_map(|v| {
                v.split(':')
                    .map(|s| s.split('.').next().unwrap_or(s).replace('_', "-"))
                    .collect::<Vec<_>>()
            })
            .filter(|s| !s.is_empty() && s != "C" && s != "POSIX")
            .collect();
        let mut cmd = Command::new(node);
        #[cfg(windows)]
        {
            use std::os::windows::process::CommandExt;
            cmd.creation_flags(0x08000000);
        }
        let mut child = cmd
            .arg(metadata)
            .arg(config)
            .arg(resources.join("payload"))
            .arg(json!(languages).to_string())
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::inherit())
            .spawn()?;
        let input = child.stdin.take().unwrap();
        let output = child.stdout.take().unwrap();
        let worker = Arc::new(Self {
            child: Mutex::new(child),
            input: Mutex::new(input),
            next: AtomicU64::new(1),
            pending: Mutex::new(HashMap::new()),
            stopped: Mutex::new(false),
        });
        let reader = worker.clone();
        let handle = app.clone();
        thread::spawn(move || {
            for line in BufReader::new(output).lines().map_while(Result::ok) {
                let Ok(m) = serde_json::from_str::<Value>(&line) else {
                    continue;
                };
                if let Some(kind) = m["dialog"].as_str() {
                    let writer = reader.clone();
                    let kind = kind.to_string();
                    let options = m["options"].clone();
                    let id = m["id"].clone();
                    let _ = handle.run_on_main_thread(move || {
                        let reply = match native_dialog(&kind, &options) {
                            Ok(v) => json!({"dialogReply":id,"value":v}),
                            Err(e) => json!({"dialogReply":id,"error":e}),
                        };
                        let _ = writer.send(&reply);
                    });
                } else if let Some(event) = m["event"].as_str() {
                    if let Some(window) = handle.get_webview_window("main") {
                        match event {
                            "progress" => {
                                let _ = window.emit("progress", &m["value"]);
                            }
                            "reload" => {
                                let _ = window.eval("location.reload()");
                            }
                            "title" => {
                                if let Some(title) = m["value"].as_str() {
                                    let _ = window.set_title(title);
                                }
                            }
                            _ => {}
                        }
                    }
                } else if let Some(id) = m["id"].as_u64() {
                    if let Some(tx) = reader.pending.lock().unwrap().remove(&id) {
                        let _ = tx.send(if let Some(e) = m["error"].as_str() {
                            Err(e.to_owned())
                        } else {
                            Ok(m["value"].clone())
                        });
                    }
                }
            }
            *reader.stopped.lock().unwrap() = true;
            for (_, tx) in reader.pending.lock().unwrap().drain() {
                let _ = tx.send(Err("Het installatieproces is afgesloten.".into()));
            }
        });
        Ok(worker)
    }
}
fn native_dialog(kind: &str, options: &Value) -> Reply {
    let title = options["title"].as_str().unwrap_or("Thuis");
    if kind == "external" {
        let url = options["url"].as_str().ok_or("Ongeldig adres")?;
        if !url.starts_with("https://") {
            return Err("Ongeldig adres".into());
        }
        open::that_detached(url).map_err(|e| e.to_string())?;
        return Ok(Value::Null);
    }
    if kind == "question" {
        let buttons = &options["buttons"];
        let cancel = buttons[0].as_str().unwrap_or("Annuleren");
        let confirm = buttons[1].as_str().unwrap_or("OK");
        let message = options["message"].as_str().unwrap_or("");
        let detail = options["detail"].as_str().unwrap_or("");
        #[cfg(target_os = "linux")]
        let confirmed = {
            use gtk::prelude::*;
            let dialog = gtk::MessageDialog::new(
                None::<&gtk::Window>,
                gtk::DialogFlags::MODAL,
                gtk::MessageType::Question,
                gtk::ButtonsType::None,
                message,
            );
            dialog.set_title(title);
            dialog.set_secondary_text(Some(detail));
            dialog.add_button(cancel, gtk::ResponseType::Cancel);
            dialog.add_button(confirm, gtk::ResponseType::Accept);
            dialog.set_default_response(gtk::ResponseType::Cancel);
            let accepted = dialog.run() == gtk::ResponseType::Accept;
            dialog.close();
            accepted
        };
        #[cfg(not(target_os = "linux"))]
        let confirmed = {
            let answer = rfd::MessageDialog::new()
                .set_title(title)
                .set_description(format!("{}\n\n{}", message, detail))
                .set_buttons(rfd::MessageButtons::OkCancelCustom(
                    confirm.into(),
                    cancel.into(),
                ))
                .show();
            matches!(answer, rfd::MessageDialogResult::Custom(s) if s == confirm)
        };
        return Ok(json!({"response": if confirmed { 1 } else { 0 }}));
    }
    let mut form = rfd::FileDialog::new().set_title(title);
    if let Some(filters) = options["filters"].as_array() {
        for f in filters {
            let ext: Vec<_> = f["extensions"]
                .as_array()
                .into_iter()
                .flatten()
                .filter_map(Value::as_str)
                .collect();
            form = form.add_filter(f["name"].as_str().unwrap_or(""), &ext);
        }
    }
    match kind {
        "open" => {
            let paths: Vec<PathBuf> = if options["properties"]
                .as_array()
                .is_some_and(|p| p.iter().any(|v| v == "multiSelections"))
            {
                form.pick_files().unwrap_or_default()
            } else {
                form.pick_file().into_iter().collect()
            };
            Ok(json!({"canceled":paths.is_empty(),"filePaths":paths}))
        }
        "save" => {
            if let Some(name) = options["defaultPath"].as_str() {
                form = form.set_file_name(name);
            }
            let path = form.save_file();
            Ok(json!({"canceled":path.is_none(),"filePath":path}))
        }
        _ => Err("Onbekend venster".into()),
    }
}
#[tauri::command]
async fn operation(
    window: tauri::WebviewWindow,
    state: tauri::State<'_, Arc<Worker>>,
    method: String,
    args: Vec<Value>,
) -> Reply {
    if window.label() != "main" {
        return Err("Onbekend venster".into());
    }
    let worker = state.inner().clone();
    tauri::async_runtime::spawn_blocking(move || worker.call(method, args))
        .await
        .map_err(|e| e.to_string())?
}
fn main() {
    let app = tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _, _| {
            if let Some(w) = app.get_webview_window("main") {
                let _ = w.unminimize();
                let _ = w.set_focus();
            }
        }))
        .setup(|app| {
            let worker = Worker::start(app.handle())?;
            app.manage(worker.clone());
            let window = tauri::WebviewWindowBuilder::new(
                app,
                "main",
                tauri::WebviewUrl::App("index.html".into()),
            )
            .title("Thuis Installer")
            .inner_size(1180., 840.)
            .min_inner_size(900., 680.)
            .initialization_script(include_str!("bridge.js"))
            .on_navigation(|url| {
                matches!(
                    (url.scheme(), url.host_str()),
                    ("tauri", Some("localhost")) | ("http" | "https", Some("tauri.localhost"))
                ) && url.port().is_none()
                    && matches!(url.path(), "" | "/" | "/index.html")
            })
            .on_new_window(|_, _| tauri::webview::NewWindowResponse::Deny)
            .build()?;
            let w = window.clone();
            window.on_window_event(move |event| {
                if let tauri::WindowEvent::CloseRequested { api, .. } = event {
                    if !worker.pending.lock().unwrap().is_empty() {
                        api.prevent_close();
                        let _ = w.emit("progress", "Wait for the current operation to finish.");
                    }
                }
            });
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![operation])
        .build(tauri::generate_context!())
        .expect("Thuis Installer");
    app.run(|handle, event| {
        if matches!(event, tauri::RunEvent::Exit) {
            if let Some(worker) = handle.try_state::<Arc<Worker>>() {
                let mut child = worker.child.lock().unwrap();
                let _ = child.kill();
                let _ = child.wait();
            }
        }
    });
}
