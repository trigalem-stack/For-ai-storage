//! Maia 1900 нативно: разбор упакованных весов и (дальше) инференс сети.
//!
//! Веса кладёт `tools/export_maia_bin.js` в `rust/assets/maia1900.bin`.
//! Формат little-endian:
//!   "MAIA1900" | u32 версия | u32 blocks | u32 channels | u32 policy
//!   u32 слоёв | слои: u32 len(name), name, u8 kind(0x63 conv / 0x66 fc),
//!   u32 nin, u32 nout, u32 oc, u32 len(w), w(int16), u32 len(s), s(f32),
//!   u32 len(b), b(f32)
//!   u32 len(json), json со списком 1858 ходов политики
//!
//! Никаких внешних зависимостей: файл читается своим курсором, чтобы крейт
//! собирался офлайн и в CI без сети.

pub const MAGIC: &[u8; 8] = b"MAIA1900";
pub const VERSION: u32 = 1;

/// Один слой упакованной сети (свёрточный или полносвязный).
#[derive(Debug, Clone)]
pub struct Layer {
    pub name: String,
    pub conv: bool,
    pub nin: u32,
    pub nout: u32,
    /// Каналов на выходе (для свёрток) или нейронов (для fc).
    pub oc: u32,
    /// Веса в int16: настоящий вес = w[i] * s[канал].
    pub w: Vec<i16>,
    /// Шаг квантования на выходной канал.
    pub s: Vec<f32>,
    pub b: Vec<f32>,
}

/// Разобранные веса.
#[derive(Debug, Clone)]
pub struct Weights {
    pub blocks: u32,
    pub channels: u32,
    pub policy: u32,
    pub layers: Vec<Layer>,
    pub moves: Vec<String>,
}

struct Cur<'a> {
    b: &'a [u8],
    i: usize,
}

impl<'a> Cur<'a> {
    fn take(&mut self, n: usize) -> Result<&'a [u8], String> {
        if self.i + n > self.b.len() {
            return Err(format!("файл обрезан: нужно {} байт с {}", n, self.i));
        }
        let s = &self.b[self.i..self.i + n];
        self.i += n;
        Ok(s)
    }
    fn u32(&mut self) -> Result<u32, String> {
        let s = self.take(4)?;
        Ok(u32::from_le_bytes([s[0], s[1], s[2], s[3]]))
    }
    fn i16s(&mut self, n: usize) -> Result<Vec<i16>, String> {
        let s = self.take(n * 2)?;
        Ok(s.chunks_exact(2)
            .map(|c| i16::from_le_bytes([c[0], c[1]]))
            .collect())
    }
    fn f32s(&mut self, n: usize) -> Result<Vec<f32>, String> {
        let s = self.take(n)?;
        Ok(s.chunks_exact(4)
            .map(|c| f32::from_le_bytes([c[0], c[1], c[2], c[3]]))
            .collect())
    }
}

/// Читает бинарник весов. Проверки строгие: лучше упасть при загрузке,
/// чем сыграть неверный ход из-за сдвига в данных.
impl Layer {
    /// Веса в float: int16 * шаг своего выходного канала.
    pub fn weights_f32(&self) -> Vec<f32> {
        let per = if self.s.is_empty() { self.w.len() } else { self.w.len() / self.s.len() };
        let mut out = Vec::with_capacity(self.w.len());
        for (i, &v) in self.w.iter().enumerate() {
            let ch = if per == 0 { 0 } else { i / per };
            let step = *self.s.get(ch).unwrap_or(&1.0);
            out.push(v as f32 * step);
        }
        out
    }
}

pub fn load(bytes: &[u8]) -> Result<Weights, String> {
    let mut c = Cur { b: bytes, i: 0 };
    if c.take(8)? != MAGIC {
        return Err("это не файл весов Maia 1900".into());
    }
    let ver = c.u32()?;
    if ver != VERSION {
        return Err(format!("неизвестная версия весов: {}", ver));
    }
    let blocks = c.u32()?;
    let channels = c.u32()?;
    let policy = c.u32()?;
    let n = c.u32()?;
    let mut layers = Vec::with_capacity(n as usize);
    for _ in 0..n {
        let nl = c.u32()? as usize;
        let name = String::from_utf8_lossy(c.take(nl)?).to_string();
        let kind = c.take(1)?[0];
        let nin = c.u32()?;
        let nout = c.u32()?;
        let oc = c.u32()?;
        let wl = c.u32()? as usize;
        let w = c.i16s(wl)?;
        let sl = c.u32()? as usize;
        let s = c.f32s(sl)?;
        let bl = c.u32()? as usize;
        let b = c.f32s(bl)?;
        layers.push(Layer { name, conv: kind == 0x63, nin, nout, oc, w, s, b });
    }
    let jl = c.u32()? as usize;
    let json = String::from_utf8_lossy(c.take(jl)?).to_string();
    // список ходов — просто строка "a1b1","a1c1",…: разбираем без serde
    let mut moves = Vec::new();
    for part in json.split('"') {
        if part.len() == 4 && part.as_bytes()[0].is_ascii_alphabetic() {
            moves.push(part.to_string());
        }
    }
    Ok(Weights { blocks, channels, policy, layers, moves })
}

#[cfg(test)]
mod tests {
    use super::*;

    const BIN: &[u8] = include_bytes!("../assets/maia1900.bin");

    #[test]
    fn веса_читаются_и_структура_совпадает() {
        let w = load(BIN).expect("файл весов должен читаться");
        assert_eq!(w.blocks, 6, "у Maia 1900 шесть остаточных блоков");
        assert_eq!(w.channels, 64);
        assert_eq!(w.policy, 1858, "1858 возможных ходов в политике");
        assert_eq!(w.moves.len(), 1858, "список ходов политики полный");
        assert_eq!(w.moves[0], "a1b1");
        assert!(w.layers.len() >= 20, "слоёв должно быть много: {}", w.layers.len());
        // каждый слой обязан иметь веса под свою форму
        for l in &w.layers {
            assert!(!l.w.is_empty(), "слой {} без весов", l.name);
        }
    }
}
