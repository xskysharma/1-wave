//! Speech to text for the search, on this computer only. Nothing here opens a file or a connection:
//! the app hands over the bytes of the voice pack and the sound of the microphone.

use std::ffi::{c_char, CString};
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::time::Instant;
use tinyasr::{Event, Files, Models, Options, Session, Transcription, Word, DEFAULT_BEAM};

/// Twenty seconds at 16 kHz: far more than anyone needs to name a song.
const LONGEST: usize = 20 * 16_000;

pub struct Voice {
    // Borrows `models`, so it stands before it: fields are dropped in this order.
    session: Option<Session<'static>>,
    models: Box<Models>,
    sound: Vec<f32>,
    said: Vec<Word>,
    draft: String,
}

fn text(words: &[Word]) -> String {
    let mut out = String::new();
    for w in words {
        if !out.is_empty() && !w.join { out.push(' '); }
        out.push_str(w.text.trim());
    }
    out.replace(['\n', '\0'], " ").trim().to_string()
}

impl Voice {
    pub fn open(asr: &[u8], vad: &[u8], threads: usize) -> Option<Voice> {
        let mut models = Box::new(Models::load(Files { asr, vad }).ok()?);
        models.set_threads(threads.clamp(1, 4));
        Some(Voice { session: None, models, sound: Vec::new(), said: Vec::new(), draft: String::new() })
    }

    pub fn start(&mut self) {
        self.session = None;
        self.sound.clear();
        self.said.clear();
        self.draft.clear();
        // Safe: the box keeps its place, is never replaced, and outlives the session.
        let models: &'static Models = unsafe { &*(&*self.models as *const Models) };
        let since = Instant::now();
        let clock: Box<dyn Fn() -> f64> = Box::new(move || since.elapsed().as_secs_f64());
        self.session = Some(Session::new(models, &["hi"], Options { clock: Some(clock), ..Options::default() }));
    }

    fn take(&mut self, events: Vec<Event>) -> bool {
        let mut done = false;
        for e in events {
            match e {
                Event::Commit(w) => { done |= !w.is_empty(); self.said.extend(w); }
                Event::Replace(w) => self.said = w,
                Event::Partial { open, tail } => {
                    let now = text(&[&self.said[..], &open[..], &tail[..]].concat());
                    // The last full draft is a reading of its own; a shorter one is only the end of it.
                    if now.chars().count() * 5 >= self.draft.chars().count() * 4 { self.draft = now; }
                }
                _ => {}
            }
        }
        done
    }

    /// Whether the speaker has finished.
    pub fn push(&mut self, sound: &[f32]) -> bool {
        let room = LONGEST.saturating_sub(self.sound.len());
        let sound = &sound[..sound.len().min(room)];
        let Some(session) = self.session.as_mut() else { return true };
        self.sound.extend_from_slice(sound);
        let events = session.push(sound);
        self.take(events) || self.sound.len() >= LONGEST
    }

    pub fn draft(&self) -> String {
        if self.draft.is_empty() { text(&self.said) } else { self.draft.clone() }
    }

    /// Everything it may have been, the surest first.
    pub fn finish(&mut self) -> Vec<String> {
        let Some(mut session) = self.session.take() else { return Vec::new() };
        let events = session.finish();
        drop(session);
        self.take(events);
        let mut again = Transcription::new(&self.models, &self.sound, &["hi"], DEFAULT_BEAM);
        let mut whole = Vec::new();
        while let Some(piece) = again.next() { whole.extend(piece); }
        let mut out: Vec<String> = Vec::new();
        for r in [text(&self.said), self.draft.clone(), text(&whole)] {
            if !r.is_empty() && !out.contains(&r) { out.push(r); }
        }
        self.sound = Vec::new();
        out
    }
}

fn give(s: String) -> *mut c_char { CString::new(s).map_or(std::ptr::null_mut(), CString::into_raw) }

/// # Safety
/// Both buffers hold as many bytes as said. Null means that the pack cannot be read.
#[no_mangle]
pub unsafe extern "C" fn wave_voice_open(asr: *const u8, asr_len: i64, vad: *const u8, vad_len: i64, threads: i32) -> *mut Voice {
    if asr.is_null() || vad.is_null() || asr_len <= 0 || vad_len <= 0 { return std::ptr::null_mut(); }
    let (a, v) = (std::slice::from_raw_parts(asr, asr_len as usize), std::slice::from_raw_parts(vad, vad_len as usize));
    catch_unwind(|| Voice::open(a, v, threads.max(1) as usize)).ok().flatten()
        .map_or(std::ptr::null_mut(), |v| Box::into_raw(Box::new(v)))
}

/// # Safety
/// `v` comes from `wave_voice_open`, and one thread at a time uses it. 1 when it listens.
#[no_mangle]
pub unsafe extern "C" fn wave_voice_start(v: *mut Voice) -> i32 {
    let Some(v) = v.as_mut() else { return 0 };
    catch_unwind(AssertUnwindSafe(|| v.start())).is_ok() as i32
}

/// # Safety
/// As above; `sound` holds `n` samples at 16 kHz. 1 when the speaker has finished, 0 to go on, -1 when it broke.
#[no_mangle]
pub unsafe extern "C" fn wave_voice_push(v: *mut Voice, sound: *const f32, n: i32) -> i32 {
    let Some(v) = v.as_mut() else { return -1 };
    if sound.is_null() || n <= 0 { return 0; }
    let s = std::slice::from_raw_parts(sound, n as usize);
    catch_unwind(AssertUnwindSafe(|| v.push(s) as i32)).unwrap_or(-1)
}

/// # Safety
/// As above. The text so far, to be given back to `wave_voice_text_free`.
#[no_mangle]
pub unsafe extern "C" fn wave_voice_draft(v: *mut Voice) -> *mut c_char {
    v.as_ref().map_or(std::ptr::null_mut(), |v| give(v.draft()))
}

/// # Safety
/// As above. One reading a line, to be given back to `wave_voice_text_free`.
#[no_mangle]
pub unsafe extern "C" fn wave_voice_finish(v: *mut Voice) -> *mut c_char {
    let Some(v) = v.as_mut() else { return std::ptr::null_mut() };
    catch_unwind(AssertUnwindSafe(|| v.finish())).map_or(std::ptr::null_mut(), |r| give(r.join("\n")))
}

/// # Safety
/// A text from this library, once.
#[no_mangle]
pub unsafe extern "C" fn wave_voice_text_free(s: *mut c_char) { if !s.is_null() { drop(CString::from_raw(s)); } }

/// # Safety
/// From `wave_voice_open`, once.
#[no_mangle]
pub unsafe extern "C" fn wave_voice_close(v: *mut Voice) { if !v.is_null() { drop(Box::from_raw(v)); } }

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn a_broken_pack_is_refused() {
        assert!(Voice::open(b"not a pack", b"nor this", 1).is_none());
        unsafe {
            assert!(wave_voice_open(std::ptr::null(), 0, std::ptr::null(), 0, 1).is_null());
            assert_eq!(wave_voice_push(std::ptr::null_mut(), std::ptr::null(), 0), -1);
            wave_voice_close(std::ptr::null_mut());
        }
    }
}
