mod engine;

use engine::Engine;
use jni::objects::{JByteArray, JClass, JObject, JObjectArray, JString};
use jni::sys::{jboolean, jlong, jobjectArray, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use std::sync::Mutex;

static ENGINES: Mutex<Vec<usize>> = Mutex::new(Vec::new());

fn engine_from<'a>(handle: jlong) -> Option<&'a Engine> {
    if handle <= 0 {
        return None;
    }
    unsafe { (handle as *const Engine).as_ref() }
}

fn engine_from_mut<'a>(handle: jlong) -> Option<&'a mut Engine> {
    if handle <= 0 {
        return None;
    }
    unsafe { (handle as *mut Engine).as_mut() }
}

fn to_jstring_array<'local>(env: &mut JNIEnv<'local>, items: &[String]) -> jobjectArray {
    let Ok(arr) = env.new_object_array(items.len() as i32, "java/lang/String", JObject::null()) else {
        return std::ptr::null_mut();
    };
    for (i, s) in items.iter().enumerate() {
        if let Ok(js) = env.new_string(s) {
            if env.set_object_array_element(&arr, i as i32, js).is_err() {
                return std::ptr::null_mut();
            }
        }
    }
    arr.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_atria_board_prediction_NativePredictionEngine_nativeCreate<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    data: JByteArray<'local>,
) -> jlong {
    let bytes = match env.convert_byte_array(&data) {
        Ok(b) => b,
        Err(_) => return 0,
    };
    let Some(engine) = Engine::from_bytes(&bytes) else {
        return 0;
    };
    let ptr = Box::into_raw(Box::new(engine)) as jlong;
    if let Ok(mut guard) = ENGINES.lock() {
        guard.push(ptr as usize);
    }
    ptr
}

#[no_mangle]
pub extern "system" fn Java_com_atria_board_prediction_NativePredictionEngine_nativeDestroy(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle <= 0 {
        return;
    }
    if let Ok(mut guard) = ENGINES.lock() {
        guard.retain(|&p| p != handle as usize);
    }
    unsafe {
        drop(Box::from_raw(handle as *mut Engine));
    }
}

#[no_mangle]
pub extern "system" fn Java_com_atria_board_prediction_NativePredictionEngine_nativeSuggestNext<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    prev_words: JObjectArray<'local>,
) -> jobjectArray {
    let Some(engine) = engine_from(handle) else {
        return to_jstring_array(&mut env, &[]);
    };
    let len = env.get_array_length(&prev_words).unwrap_or(0);
    let mut words = Vec::with_capacity(len as usize);
    for i in 0..len {
        if let Ok(obj) = env.get_object_array_element(&prev_words, i) {
            let js = JString::from(obj);
            let owned = env.get_string(&js).ok().map(|s| s.to_string_lossy().into_owned());
            if let Some(s) = owned {
                words.push(s);
            }
        }
    }
    let result = engine.suggest_next(&words);
    to_jstring_array(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_atria_board_prediction_NativePredictionEngine_nativeSuggestForWord<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    prefix: JString<'local>,
) -> jobjectArray {
    let Some(engine) = engine_from(handle) else {
        return to_jstring_array(&mut env, &[]);
    };
    let p = env
        .get_string(&prefix)
        .map(|s| s.to_string_lossy().into_owned())
        .unwrap_or_default();
    let result = engine.suggest_for_word(&p);
    to_jstring_array(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_atria_board_prediction_NativePredictionEngine_nativeIsKnownWord<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    word: JString<'local>,
) -> jboolean {
    let Some(engine) = engine_from(handle) else {
        return JNI_FALSE;
    };
    let w = match env.get_string(&word) {
        Ok(s) => s.to_string_lossy().into_owned(),
        Err(_) => return JNI_FALSE,
    };
    if engine.is_known_word(&w) { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_atria_board_prediction_NativePredictionEngine_nativeCorrect<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    word: JString<'local>,
) -> jni::sys::jstring {
    let Some(engine) = engine_from(handle) else {
        return std::ptr::null_mut();
    };
    let w = match env.get_string(&word) {
        Ok(s) => s.to_string_lossy().into_owned(),
        Err(_) => return std::ptr::null_mut(),
    };
    match engine.correct(&w) {
        Some(c) => env.new_string(c).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_atria_board_prediction_NativePredictionEngine_nativeLearn<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    word: JString<'local>,
) {
    let Some(engine) = engine_from_mut(handle) else {
        return;
    };
    if let Ok(s) = env.get_string(&word) {
        engine.learn(&s.to_string_lossy());
    }
}

#[no_mangle]
pub extern "system" fn Java_com_atria_board_prediction_NativePredictionEngine_nativeLearnTransition<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    prev: JString<'local>,
    next: JString<'local>,
) {
    let Some(engine) = engine_from_mut(handle) else {
        return;
    };
    let Ok(a) = env.get_string(&prev) else { return };
    let Ok(b) = env.get_string(&next) else { return };
    engine.learn_transition(&a.to_string_lossy(), &b.to_string_lossy());
}

#[cfg(test)]
mod tests {
    use super::*;

    fn pack(words: &[(&str, u32)], bigrams: &[(usize, usize, u32)]) -> Vec<u8> {
        let mut out = Vec::new();
        out.extend_from_slice(&0x4252_5441u32.to_le_bytes());
        out.extend_from_slice(&1u32.to_le_bytes());
        out.extend_from_slice(&(words.len() as u32).to_le_bytes());
        out.extend_from_slice(&(bigrams.len() as u32).to_le_bytes());
        for (w, f) in words {
            out.extend_from_slice(&f.to_le_bytes());
            out.push(w.len() as u8);
            out.extend_from_slice(w.as_bytes());
        }
        for &(a, b, c) in bigrams {
            out.extend_from_slice(&(a as u16).to_le_bytes());
            out.extend_from_slice(&(b as u16).to_le_bytes());
            out.extend_from_slice(&c.to_le_bytes());
        }
        out
    }

    fn sample_engine() -> Engine {
        let words = [
            ("the", 900), ("hello", 800), ("help", 700), ("world", 600),
            ("there", 500), ("he", 400), ("go", 300), ("to", 250),
            ("of", 200), ("friend", 100), ("make", 90), ("take", 80),
            ("morning", 70), ("evening", 60), ("quick", 50),
        ];
        let bigrams = [(0, 1, 500), (0, 2, 300), (1, 3, 400), (6, 7, 350)];
        Engine::from_bytes(&pack(&words, &bigrams)).unwrap()
    }

    #[test]
    fn parses_and_knows_words() {
        let e = sample_engine();
        assert!(e.is_known_word("hello"));
        assert!(e.is_known_word("HELLO"));
        assert!(!e.is_known_word("helllo"));
        assert!(!e.is_known_word("123"));
    }

    #[test]
    fn prefix_completion_is_frequency_ranked() {
        let e = sample_engine();
        assert_eq!(e.suggest_for_word("hel"), vec!["hello", "help"]);
        assert_eq!(e.suggest_for_word(" HE"), vec!["hello", "help", "he"]);
        assert!(e.suggest_for_word("zzz").is_empty());
    }

    #[test]
    fn next_word_predictions() {
        let e = sample_engine();
        let prev = vec!["the".to_string()];
        assert_eq!(&e.suggest_next(&prev)[..2], &["hello", "help"]);
        assert!(e.suggest_next(&["go".to_string()]).contains(&"to".to_string()));
    }

    #[test]
    fn edit_distance_one_and_two_correction() {
        let e = sample_engine();
        assert_eq!(e.correct("helllo"), Some("hello".to_string()));
        assert_eq!(e.correct("helo"), Some("hello".to_string()));
        assert_eq!(e.correct("wrld"), Some("world".to_string()));
        assert_eq!(e.correct("hello"), None); // known word
    }

    #[test]
    fn learning_adds_words_and_transitions() {
        let mut e = sample_engine();
        e.learn("atria");
        assert!(e.is_known_word("atria"));
        assert!(e.suggest_for_word("atr").contains(&"atria".to_string()));
        e.learn_transition("hello", "atria");
        assert_eq!(e.suggest_next(&["hello".to_string()])[0], "atria");
    }
}
