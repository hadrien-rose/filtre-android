//! filtre <photo> <sortie.jpg> <preset.xmp>…
//! Applique les presets, dans l'ordre, à une COPIE de la photo (l'original n'est jamais écrit) et imprime une ligne JSON.
use lightcraft_engine::Session;
use lightcraft_engine::export::{ExportOptions, export_photo, write_file};
use lightcraft_engine::presets::parse_preset_file;
use serde_json::json;
use std::process::ExitCode;

fn run(args: &[String]) -> Result<serde_json::Value, String> {
    let [input, output, presets @ ..] = args else {
        return Err("usage : filtre <photo> <sortie.jpg> <preset.xmp>…".into());
    };
    if presets.is_empty() {
        return Err("aucun preset".into());
    }
    let quality: u8 = std::env::var("FILTRE_QUALITE").ok().and_then(|q| q.parse().ok()).filter(|q| (1..=100).contains(q)).unwrap_or(92);
    let started = std::time::Instant::now();
    let mut s = Session::new().with_fs().with_system_clock();
    let abs = std::fs::canonicalize(input).map_err(|e| format!("{input}: {e}"))?;
    let r = s.execute("library.import", &json!({"paths": [abs]})).map_err(|e| e.to_string())?;
    let id = r["imported"][0].as_u64().ok_or_else(|| format!("{input}: photo illisible"))?;
    s.execute("library.select", &json!({"ids": [id], "active": id})).map_err(|e| e.to_string())?;
    for (n, preset) in presets.iter().enumerate() {
        let bytes = std::fs::read(preset).map_err(|e| format!("{preset}: {e}"))?;
        let mut list = parse_preset_file(preset, &bytes).map_err(|e| format!("{preset}: {e}"))?;
        let mut p = list.pop().ok_or_else(|| format!("{preset}: aucun preset"))?;
        if !list.is_empty() {
            return Err(format!("{preset}: plusieurs presets dans ce fichier"));
        }
        let id = format!("filtre.{n}");
        p.id = id.clone();
        s.presets.push(p);
        s.execute("preset.apply", &json!({"id": id})).map_err(|e| e.to_string())?;
    }
    let o = ExportOptions::from_params(&json!({"format": "jpg", "quality": quality})).map_err(|e| e.to_string())?;
    let e = export_photo(&mut s, lightcraft_engine::catalog::PhotoId(id), &o, 1)?;
    s.original_guard().check(std::path::Path::new(output)).map_err(|err| err.to_string())?;
    write_file(output, &e.bytes)?;
    Ok(json!({"path": output, "width": e.width, "height": e.height, "ms": started.elapsed().as_millis()}))
}

fn main() -> ExitCode {
    let args: Vec<String> = std::env::args().skip(1).collect();
    match run(&args) {
        Ok(v) => { println!("{v}"); ExitCode::SUCCESS }
        Err(e) => { eprintln!("filtre : {e}"); ExitCode::FAILURE }
    }
}
