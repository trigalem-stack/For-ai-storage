//! C-интерфейс для Android: те же веса и тот же проход, что в тестах.
//! Вызывается из Java через JNI (см. MainActivity.java). Всё, что делает
//! нативная часть, — считает сеть; выбор хода и правила остаются в JS, чтобы
//! поведение приложения не менялось.

use crate::conv::forward;
use crate::maia::{load, Model};
use std::sync::OnceLock;

static MODEL: OnceLock<Model> = OnceLock::new();

/// Инициализация: байты файла весов. Возвращает 1 при успехе, 0 при ошибке.
#[no_mangle]
pub extern "C" fn maia_load(ptr: *const u8, len: usize) -> i32 {
    if ptr.is_null() || len == 0 {
        return 0;
    }
    let bytes = unsafe { std::slice::from_raw_parts(ptr, len) };
    match load(bytes).and_then(|w| Model::from_weights(&w)) {
        Ok(m) => MODEL.set(m).is_ok() as i32 | 1,
        Err(_) => 0,
    }
}

/// Сколько плоскостей ждёт сеть (112).
#[no_mangle]
pub extern "C" fn maia_planes() -> i32 {
    MODEL.get().map(|m| m.planes as i32).unwrap_or(0)
}

/// Пакетный проход: count позиций подряд (planes*64 float каждая) считаются
/// в `threads` потоков. Результаты кладутся так же подряд:
/// policy — count * 5120 float, wdl — count * 3 float.
#[no_mangle]
pub extern "C" fn maia_forward_batch(
    planes: *const f32,
    count: usize,
    threads: usize,
    policy_out: *mut f32,
    wdl_out: *mut f32,
) -> i32 {
    let m = match MODEL.get() {
        Some(m) => m,
        None => return 0,
    };
    if planes.is_null() || policy_out.is_null() || wdl_out.is_null() || count == 0 {
        return 0;
    }
    let per = m.planes * 64;
    let all = unsafe { std::slice::from_raw_parts(planes, per * count) };
    let batch: Vec<Vec<f32>> = all.chunks(per).map(|c| c.to_vec()).collect();
    let res = crate::conv::forward_batch(m, &batch, threads);
    unsafe {
        for (i, (policy, wdl)) in res.iter().enumerate() {
            std::ptr::copy_nonoverlapping(policy.as_ptr(), policy_out.add(i * policy.len()), policy.len());
            std::ptr::copy_nonoverlapping(wdl.as_ptr(), wdl_out.add(i * 3), 3);
        }
    }
    1
}

/// Один проход: плоскости (planes*64 float) → логиты политики и W/D/L.
/// Возвращает 0 при ошибке (модель не загружена, нулевые указатели).
#[no_mangle]
pub extern "C" fn maia_forward(
    planes: *const f32,
    policy_out: *mut f32,
    wdl_out: *mut f32,
) -> i32 {
    let m = match MODEL.get() {
        Some(m) => m,
        None => return 0,
    };
    if planes.is_null() || policy_out.is_null() || wdl_out.is_null() {
        return 0;
    }
    let n = m.planes * 64;
    let input = unsafe { std::slice::from_raw_parts(planes, n) };
    let (policy, wdl) = forward(m, input);
    unsafe {
        std::ptr::copy_nonoverlapping(policy.as_ptr(), policy_out, policy.len());
        std::ptr::copy_nonoverlapping(wdl.as_ptr(), wdl_out, 3);
    }
    1
}
