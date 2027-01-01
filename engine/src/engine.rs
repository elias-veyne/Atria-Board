use std::collections::HashMap;

const ALPHABET: &[u8] = b"abcdefghijklmnopqrstuvwxyz";
const NONE: u32 = u32::MAX;

pub struct Trie {
    children: Vec<[u32; 26]>,
    word_idx: Vec<u32>,
}

impl Trie {
    pub fn new() -> Self {
        Self {
            children: vec![[NONE; 26]],
            word_idx: vec![NONE],
        }
    }

    pub fn insert(&mut self, word: &str, idx: u32) {
        let mut node = 0usize;
        for b in word.bytes() {
            let c = (b - b'a') as usize;
            if c >= 26 {
                return;
            }
            let next = self.children[node][c];
            if next == NONE {
                let new_node = self.children.len() as u32;
                self.children.push([NONE; 26]);
                self.word_idx.push(NONE);
                self.children[node][c] = new_node;
                node = new_node as usize;
            } else {
                node = next as usize;
            }
        }
        self.word_idx[node] = idx;
    }

    pub fn traverse(&self, prefix: &str) -> Option<u32> {
        let mut node = 0usize;
        for b in prefix.bytes() {
            let c = (b - b'a') as usize;
            if c >= 26 {
                return None;
            }
            let next = self.children[node][c];
            if next == NONE {
                return None;
            }
            node = next as usize;
        }
        Some(node as u32)
    }

    /// Collect up to `limit` word indices below `start_node`.
    pub fn collect(&self, start_node: u32, limit: usize, out: &mut Vec<u32>) {
        let mut stack = vec![start_node];
        while let Some(n) = stack.pop() {
            let idx = self.word_idx[n as usize];
            if idx != NONE {
                out.push(idx);
                if out.len() >= limit {
                    return;
                }
            }
            let children = &self.children[n as usize];
            for c in (0..26).rev() {
                let next = children[c];
                if next != NONE {
                    stack.push(next);
                }
            }
        }
    }
}

pub struct Engine {
    words: Vec<String>,
    freqs: Vec<u32>,
    word_index: HashMap<String, u32>,
    bigrams: HashMap<u64, u32>,
    learned: HashMap<String, u32>,
    learned_transitions: HashMap<(String, String), u32>,
    trie: Trie,
}

impl Engine {
    pub fn from_bytes(data: &[u8]) -> Option<Self> {
        if data.len() < 16 {
            return None;
        }
        let r = |off: usize| -> Option<u32> {
            let b = data.get(off..off + 4)?;
            Some(u32::from_le_bytes([b[0], b[1], b[2], b[3]]))
        };
        let magic = r(0)?;
        if magic != 0x4252_5441 {
            return None;
        }
        if r(4)? != 1 {
            return None;
        }
        let word_count = r(8)? as usize;
        let bigram_count = r(12)? as usize;
        if word_count > 65535 || bigram_count > 500_000 {
            return None;
        }

        let mut pos = 16usize;
        let mut words = Vec::with_capacity(word_count);
        let mut freqs = Vec::with_capacity(word_count);
        let mut word_index = HashMap::with_capacity(word_count);
        let mut trie = Trie::new();
        for i in 0..word_count {
            let freq = r(pos)?;
            pos += 4;
            let len = *data.get(pos)? as usize;
            pos += 1;
            let bytes = data.get(pos..pos + len)?;
            pos += len;
            let word = std::str::from_utf8(bytes).ok()?.to_string();
            word_index.insert(word.clone(), i as u32);
            trie.insert(&word, i as u32);
            words.push(word);
            freqs.push(freq);
        }

        let mut bigrams = HashMap::with_capacity(bigram_count);
        for _ in 0..bigram_count {
            let b = data.get(pos..pos + 8)?;
            pos += 8;
            let w1 = u16::from_le_bytes([b[0], b[1]]) as u64;
            let w2 = u16::from_le_bytes([b[2], b[3]]) as u64;
            let cnt = u32::from_le_bytes([b[4], b[5], b[6], b[7]]);
            bigrams.insert((w1 << 16) | w2, cnt);
        }

        Some(Self {
            words,
            freqs,
            word_index,
            bigrams,
            learned: HashMap::new(),
            learned_transitions: HashMap::new(),
            trie,
        })
    }

    fn normalize(word: &str) -> Option<String> {
        let w = word.trim().to_lowercase();
        if w.is_empty() || w.len() > 32 || !w.bytes().all(|b| b.is_ascii_lowercase()) {
            return None;
        }
        Some(w)
    }

    fn score_of(&self, word: &str, base_freq: u32) -> i64 {
        let learned = self.learned.get(word).copied().unwrap_or(0) as i64;
        base_freq as i64 + learned * 10_000_000
    }

    pub fn learn(&mut self, word: &str) {
        let w = match Self::normalize(word) {
            Some(w) => w,
            None => return,
        };
        *self.learned.entry(w.clone()).or_insert(0) += 1;
        if !self.word_index.contains_key(&w) {
            let idx = self.words.len() as u32;
            self.word_index.insert(w.clone(), idx);
            self.trie.insert(&w, idx);
            self.words.push(w);
            self.freqs.push(0);
        }
    }

    pub fn learn_transition(&mut self, prev: &str, next: &str) {
        let a = match Self::normalize(prev) {
            Some(a) => a,
            None => return,
        };
        let b = match Self::normalize(next) {
            Some(b) => b,
            None => return,
        };
        *self
            .learned_transitions
            .entry((a, b))
            .or_insert(0) += 1;
    }

    pub fn is_known_word(&self, word: &str) -> bool {
        match Self::normalize(word) {
            Some(w) => self.word_index.contains_key(&w) || self.learned.contains_key(&w),
            None => false,
        }
    }

    pub fn suggest_for_word(&self, prefix: &str) -> Vec<String> {
        let p = match Self::normalize(prefix) {
            Some(p) => p,
            None => return Vec::new(),
        };
        let mut idxs = Vec::new();
        if let Some(node) = self.trie.traverse(&p) {
            self.trie.collect(node, self.words.len(), &mut idxs);
        }
        let mut scored: Vec<(String, i64)> = Vec::with_capacity(idxs.len());
        for idx in idxs {
            let w = &self.words[idx as usize];
            scored.push((w.clone(), self.score_of(w, self.freqs[idx as usize])));
        }
        for (w, c) in &self.learned {
            if w.starts_with(&p) && !self.word_index.contains_key(w) {
                scored.push((w.clone(), *c as i64 * 10_000_000));
            }
        }
        scored.sort_by(|a, b| b.1.cmp(&a.1).then_with(|| a.0.cmp(&b.0)));
        scored.truncate(3);
        scored.into_iter().map(|(w, _)| w).collect()
    }

    pub fn suggest_next(&self, prev_words: &[String]) -> Vec<String> {
        let last = match prev_words.last().and_then(|s| Self::normalize(s)) {
            Some(l) => l,
            None => return self.top_frequent(3, ""),
        };
        let mut scores: HashMap<String, i64> = HashMap::new();
        if let Some(&last_idx) = self.word_index.get(&last) {
            for (&k, &cnt) in &self.bigrams {
                if (k >> 16) == last_idx as u64 {
                    let w2 = (k & 0xFFFF) as usize;
                    let w = &self.words[w2];
                    *scores.entry(w.clone()).or_insert(0) += cnt as i64 * 1000;
                }
            }
        }
        for ((a, b), cnt) in &self.learned_transitions {
            if a == &last {
                *scores.entry(b.clone()).or_insert(0) += *cnt as i64 * 10_000_000;
            }
        }
        if scores.is_empty() {
            return self.top_frequent(3, &last);
        }
        let mut ranked: Vec<(String, i64)> = scores.into_iter().collect();
        ranked.sort_by(|a, b| b.1.cmp(&a.1).then_with(|| a.0.cmp(&b.0)));
        let mut out: Vec<String> = ranked
            .into_iter()
            .map(|(w, _)| w)
            .filter(|w| w != &last)
            .take(3)
            .collect();
        if out.len() < 3 {
            for w in self.top_frequent(6, &last) {
                if out.len() >= 3 {
                    break;
                }
                if !out.contains(&w) {
                    out.push(w);
                }
            }
        }
        out
    }

    fn top_frequent(&self, n: usize, exclude: &str) -> Vec<String> {
        self.words
            .iter()
            .filter(|w| w.as_str() != exclude)
            .take(n)
            .cloned()
            .collect()
    }

    pub fn correct(&self, word: &str) -> Option<String> {
        let w = Self::normalize(word)?;
        if w.len() < 3 || self.is_known_word(&w) {
            return None;
        }
        let bytes = w.as_bytes();
        let mut best: Option<(String, i64)> = None;
        let mut seen: std::collections::HashSet<String> = std::collections::HashSet::new();

        let mut consider = |cand: String, dist: i64| {
            if cand == w || !seen.insert(cand.clone()) {
                return;
            }
            let base = self.word_index.get(&cand).map(|&i| self.freqs[i as usize]).unwrap_or(0);
            if !self.learned.contains_key(&cand) {
                if dist == 1 && base < 50 {
                    return;
                }
                if dist == 2 && (base < 5000 || w.len() < 5) {
                    return;
                }
            }
            let s = self.score_of(&cand, base) - dist * 1_000_000;
            match &best {
                Some((_, bs)) if *bs >= s => {}
                _ => best = Some((cand, s)),
            }
        };

        // Deletions
        for i in 0..bytes.len() {
            let mut c = String::with_capacity(bytes.len() - 1);
            c.push_str(&w[..i]);
            c.push_str(&w[i + 1..]);
            consider(c, 1);
        }
        // Transpositions
        for i in 0..bytes.len().saturating_sub(1) {
            let mut c = String::with_capacity(w.len());
            c.push_str(&w[..i]);
            c.push(bytes[i + 1] as char);
            c.push(bytes[i] as char);
            c.push_str(&w[i + 2..]);
            consider(c, 1);
        }
        // Substitutions
        for i in 0..bytes.len() {
            for &ch in ALPHABET {
                let mut c = String::with_capacity(w.len());
                c.push_str(&w[..i]);
                c.push(ch as char);
                c.push_str(&w[i + 1..]);
                consider(c, 1);
            }
        }
        // Insertions
        for i in 0..=bytes.len() {
            for &ch in ALPHABET {
                let mut c = String::with_capacity(w.len() + 1);
                c.push_str(&w[..i]);
                c.push(ch as char);
                c.push_str(&w[i..]);
                consider(c, 1);
            }
        }
        if best.is_some() {
            return best.map(|(w, _)| w);
        }

        // Edit distance 2 via length-bucket scan.
        if w.len() < 5 {
            return None;
        }
        let mut best2: Option<(String, i64)> = None;
        for (i, cand) in self.words.iter().enumerate() {
            let d = cand.len() as isize - w.len() as isize;
            if d < -2 || d > 2 || self.freqs[i] < 5000 {
                continue;
            }
            if damerau_bounded(&w, cand, 2) <= 2 {
                let s = self.score_of(cand, self.freqs[i]) - 2_000_000;
                match &best2 {
                    Some((_, bs)) if *bs >= s => {}
                    _ => best2 = Some((cand.clone(), s)),
                }
            }
        }
        best2.map(|(w, _)| w)
    }

}

fn damerau_bounded(a: &str, b: &str, max: usize) -> usize {
    let ab = a.as_bytes();
    let bb = b.as_bytes();
    let la = ab.len();
    let lb = bb.len();
    if la.abs_diff(lb) > max {
        return max + 1;
    }
    let mut prev2 = vec![0usize; lb + 1];
    let mut prev: Vec<usize> = (0..=lb).collect();
    let mut curr = vec![0usize; lb + 1];
    for i in 1..=la {
        curr[0] = i;
        let mut row_min = i;
        for j in 1..=lb {
            let cost = usize::from(ab[i - 1] != bb[j - 1]);
            let mut v = (prev[j] + 1).min(curr[j - 1] + 1).min(prev[j - 1] + cost);
            if i > 1 && j > 1 && ab[i - 1] == bb[j - 2] && ab[i - 2] == bb[j - 1] {
                v = v.min(prev2[j - 2] + 1);
            }
            curr[j] = v;
            row_min = row_min.min(v);
        }
        if row_min > max {
            return max + 1;
        }
        std::mem::swap(&mut prev2, &mut prev);
        std::mem::swap(&mut prev, &mut curr);
    }
    prev[lb]
}
