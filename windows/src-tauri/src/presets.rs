use directories::ProjectDirs;
use mpsound_dsp::DspParams;
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::PathBuf;

const SHARED_PRESETS_JSON: &str = include_str!("../../../shared/presets.json");

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SharedPresetsFile {
    presets: Vec<RawSharedPreset>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawSharedPreset {
    id: String,
    name: String,
    category: String,
    gains10_db: [f32; 10],
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DesktopPreset {
    pub id: String,
    pub name: String,
    pub category: String,
    pub is_custom: bool,
    pub gains10_db: [f32; 10],
    #[serde(default)]
    pub full_params: Option<DspParams>,
}

pub struct PresetStore {
    config_dir: PathBuf,
}

impl PresetStore {
    pub fn new() -> Self {
        let config_dir = ProjectDirs::from("com", "mpsound", "MPSoundPro")
            .map(|d| d.config_dir().to_path_buf())
            .unwrap_or_else(|| std::env::temp_dir().join("mpsound_pro"));
        let _ = fs::create_dir_all(&config_dir);
        Self { config_dir }
    }

    fn custom_presets_path(&self) -> PathBuf {
        self.config_dir.join("custom_presets.json")
    }

    fn active_params_path(&self) -> PathBuf {
        self.config_dir.join("active_params.json")
    }

    pub fn load_built_in_presets(&self) -> Vec<DesktopPreset> {
        let parsed: SharedPresetsFile =
            serde_json::from_str(SHARED_PRESETS_JSON).expect("embedded shared/presets.json must be valid");
        parsed
            .presets
            .into_iter()
            .map(|p| DesktopPreset {
                id: p.id,
                name: p.name,
                category: p.category,
                is_custom: false,
                gains10_db: p.gains10_db,
                full_params: None,
            })
            .collect()
    }

    pub fn load_custom_presets(&self) -> Vec<DesktopPreset> {
        let path = self.custom_presets_path();
        let Ok(raw) = fs::read_to_string(path) else {
            return Vec::new();
        };
        serde_json::from_str(&raw).unwrap_or_default()
    }

    pub fn load_all_presets(&self) -> Vec<DesktopPreset> {
        let mut all = self.load_built_in_presets();
        all.extend(self.load_custom_presets());
        all
    }

    pub fn save_custom_preset(&self, name: String, params: DspParams) -> Result<DesktopPreset, String> {
        let trimmed = name.trim();
        let final_name = if trimmed.is_empty() {
            "Custom Studio".to_string()
        } else {
            trimmed.to_string()
        };
        let sanitized = params.sanitized();
        let ts = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_millis())
            .unwrap_or(0);
        let preset = DesktopPreset {
            id: format!("custom_{ts}"),
            name: final_name,
            category: "custom".to_string(),
            is_custom: true,
            gains10_db: sanitized.band_gains_db,
            full_params: Some(sanitized),
        };

        let mut custom = self.load_custom_presets();
        custom.push(preset.clone());
        let json = serde_json::to_string_pretty(&custom).map_err(|e| e.to_string())?;
        fs::write(self.custom_presets_path(), json).map_err(|e| e.to_string())?;
        Ok(preset)
    }

    pub fn delete_custom_preset(&self, id: &str) -> Result<Vec<DesktopPreset>, String> {
        let custom: Vec<DesktopPreset> = self
            .load_custom_presets()
            .into_iter()
            .filter(|p| p.id != id)
            .collect();
        let json = serde_json::to_string_pretty(&custom).map_err(|e| e.to_string())?;
        fs::write(self.custom_presets_path(), json).map_err(|e| e.to_string())?;
        Ok(self.load_all_presets())
    }

    pub fn load_active_params(&self) -> DspParams {
        let Ok(raw) = fs::read_to_string(self.active_params_path()) else {
            return DspParams::default();
        };
        serde_json::from_str::<DspParams>(&raw)
            .map(|p| p.sanitized())
            .unwrap_or_default()
    }

    pub fn save_active_params(&self, params: &DspParams) {
        if let Ok(json) = serde_json::to_string_pretty(&params.clone().sanitized()) {
            let _ = fs::write(self.active_params_path(), json);
        }
    }
}
