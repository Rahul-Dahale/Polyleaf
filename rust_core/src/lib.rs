mod annot;
use std::collections::{HashMap, HashSet};
type V = Result<f64, &'static str>;

#[derive(Default)]
struct Sheet { cells: HashMap<String, String>, memo: HashMap<String, V>, busy: HashSet<String> }
struct P<'s, 'h> { s: &'s [u8], i: usize, sh: &'h mut Sheet }

fn split(k: &str) -> Option<(u32, u32)> {
    let (l, d) = k.split_at(k.find(|c: char| c.is_ascii_digit())?);
    if l.is_empty() || l.len() > 3 || !l.bytes().all(|b| b.is_ascii_uppercase()) { return None; }
    Some((l.bytes().fold(0, |a, b| a * 26 + (b - b'A' + 1) as u32), d.parse().ok()?))
}
fn col_name(mut c: u32) -> String {
    let mut s = String::new();
    while c > 0 { c -= 1; s.insert(0, (b'A' + (c % 26) as u8) as char); c /= 26; }
    s
}

impl Sheet {
    fn value(&mut self, k: &str) -> V {
        if let Some(v) = self.memo.get(k) { return *v; }
        let raw = self.cells.get(k).cloned().unwrap_or_default();
        let v = if let Some(f) = raw.strip_prefix('=') {
            if self.busy.len() > 200 { return Err("#DEPTH!"); }
            if !self.busy.insert(k.into()) { return Err("#CYCLE!"); }
            let src = f.replace(' ', "").to_uppercase();
            let v = if src.len() > 500 { Err("#ERROR!") } else {
                let mut p = P { s: src.as_bytes(), i: 0, sh: self };
                let v = p.cmp();
                if p.i < p.s.len() { Err("#ERROR!") } else { v }
            };
            self.busy.remove(k);
            v
        } else if raw.is_empty() { Ok(0.0) } else { raw.trim().parse().map_err(|_| "#VALUE!") };
        self.memo.insert(k.into(), v);
        v
    }
}

impl P<'_, '_> {
    fn eat(&mut self, t: &str) -> bool {
        let ok = self.s[self.i..].starts_with(t.as_bytes());
        if ok { self.i += t.len(); }
        ok
    }
    fn word(&mut self) -> String {
        let start = self.i;
        while self.i < self.s.len() && (self.s[self.i].is_ascii_alphanumeric() || self.s[self.i] == b'.') { self.i += 1; }
        String::from_utf8_lossy(&self.s[start..self.i]).into_owned()
    }
    fn cmp(&mut self) -> V {
        let a = self.add();
        for op in ["<=", ">=", "<>", "<", ">", "="] {
            if self.eat(op) {
                let b = self.add();
                let (a, b) = (a?, b?);
                return Ok(match op { "<=" => a <= b, ">=" => a >= b, "<>" => a != b, "<" => a < b, ">" => a > b, _ => a == b } as u8 as f64);
            }
        }
        a
    }
    fn add(&mut self) -> V {
        let mut a = self.mul();
        loop {
            let sign = if self.eat("+") { 1.0 } else if self.eat("-") { -1.0 } else { return a };
            let b = self.mul();
            a = a.and_then(|x| b.map(|y| x + sign * y));
        }
    }
    fn mul(&mut self) -> V {
        let mut a = self.pow();
        loop {
            let div = if self.eat("*") { false } else if self.eat("/") { true } else { return a };
            let b = self.pow();
            a = a.and_then(|x| { let y = b?; if !div { Ok(x * y) } else if y == 0.0 { Err("#DIV/0!") } else { Ok(x / y) } });
        }
    }
    fn pow(&mut self) -> V {
        let mut a = self.unary();
        while self.eat("^") { let b = self.unary(); a = a.and_then(|x| b.map(|y| x.powf(y))); }
        a
    }
    fn unary(&mut self) -> V {
        if self.eat("-") { return self.unary().map(|x| -x); }
        if self.eat("(") { let v = self.cmp(); return if self.eat(")") { v } else { Err("#ERROR!") }; }
        let w = self.word();
        if let Ok(n) = w.parse() { return Ok(n); }
        if self.eat("(") { return self.call(&w); }
        if split(&w).is_some() { self.sh.value(&w) } else { Err("#NAME?") }
    }
    fn call(&mut self, f: &str) -> V {
        let mut args = Vec::new();
        while !self.eat(")") {
            let start = self.i;
            let a = self.word();
            if self.eat(":") { let b = self.word(); args.push(self.range(&a, &b)); }
            else { self.i = start; args.push(vec![self.cmp()]); }
            if !self.eat(",") { if self.eat(")") { break; } return Err("#ERROR!"); }
        }
        apply(f, &args)
    }
    fn range(&mut self, a: &str, b: &str) -> Vec<V> {
        let (Some((c1, r1)), Some((c2, r2))) = (split(a), split(b)) else { return vec![Err("#REF!")] };
        let (cl, ch, rl, rh) = (c1.min(c2), c1.max(c2), r1.min(r2), r1.max(r2));
        if (rh - rl) as u64 * (ch - cl + 1) as u64 > 100_000 { return vec![Err("#REF!")]; }
        let mut out = Vec::new();
        for r in rl..=rh {
            for c in cl..=ch {
                let k = format!("{}{}", col_name(c), r);
                let Some(raw) = self.sh.cells.get(&k) else { continue };
                if raw.starts_with('=') || raw.trim().parse::<f64>().is_ok() { out.push(self.sh.value(&k)); }
            }
        }
        out
    }
}

fn apply(f: &str, a: &[Vec<V>]) -> V {
    let one = |i: usize| a.get(i).and_then(|v| v.first()).copied().unwrap_or(Err("#VALUE!"));
    match f {
        "IF" => return if one(0)? != 0.0 { one(1) } else if a.len() > 2 { one(2) } else { Ok(0.0) },
        "IFERROR" => return one(0).or_else(|_| one(1)),
        "COUNT" => return Ok(a.iter().flatten().filter(|v| v.is_ok()).count() as f64),
        _ => {}
    }
    let mut n = a.iter().flatten().copied().collect::<Result<Vec<f64>, _>>()?;
    n.sort_by(f64::total_cmp);
    let (sum, len): (f64, usize) = (n.iter().sum(), n.len());
    Ok(match f {
        "SUM" => sum,
        "AVERAGE" if len > 0 => sum / len as f64,
        "AVERAGE" => return Err("#DIV/0!"),
        "MIN" => n.first().copied().unwrap_or(0.0),
        "MAX" => n.last().copied().unwrap_or(0.0),
        "MEDIAN" if len > 0 => (n[(len - 1) / 2] + n[len / 2]) / 2.0,
        "ABS" => one(0)?.abs(),
        "SQRT" => { let x = one(0)?; if x < 0.0 { return Err("#NUM!"); } x.sqrt() }
        "ROUND" => { let p = 10f64.powi(one(1)? as i32); (one(0)? * p).round() / p }
        "MOD" => { let (x, y) = (one(0)?, one(1)?); if y == 0.0 { return Err("#DIV/0!"); } x - y * (x / y).floor() }
        "AND" => n.iter().all(|x| *x != 0.0) as u8 as f64,
        "OR" => n.iter().any(|x| *x != 0.0) as u8 as f64,
        "NOT" => (one(0)? == 0.0) as u8 as f64,
        "PMT" => { let (r, k, pv) = (one(0)?, one(1)?, one(2)?); if r == 0.0 { -pv / k } else { -pv * r / (1.0 - (1.0 + r).powf(-k)) } }
        _ => return Err("#NAME?"),
    })
}

/// Input and output are lines of "REF<TAB>content".
pub fn evaluate(input: &str) -> String {
    let mut sh = Sheet::default();
    sh.cells = input.lines().filter_map(|l| l.split_once('\t')).map(|(k, v)| (k.into(), v.into())).collect();
    let mut keys: Vec<String> = sh.cells.keys().cloned().collect();
    keys.sort_by_key(|k| split(k).map(|(c, r)| (r, c)));
    keys.iter().map(|k| {
        let mut shown = sh.cells[k].clone();
        if shown.starts_with('=') {
            shown = match sh.value(k) { Ok(v) => ((v * 1e10).round() / 1e10).to_string(), Err(e) => e.into() };
        }
        format!("{k}\t{shown}\n")
    }).collect()
}

#[no_mangle]
pub extern "system" fn Java_app_polyleaf_Core_evaluate<'l>(mut env: jni::JNIEnv<'l>, _o: jni::objects::JObject<'l>, input: jni::objects::JString<'l>) -> jni::sys::jstring {
    let s: String = env.get_string(&input).map(Into::into).unwrap_or_default();
    env.new_string(evaluate(&s)).map(|j| j.into_raw()).unwrap_or(std::ptr::null_mut())
}

#[cfg(test)]
mod tests {
    #[test]
    fn formulas() {
        let out = super::evaluate("A1\t2\nA2\t3\nB1\t=SUM(A1:A2)*2\nB2\t=IF(B1>5,ROUND(10/3,2),0)\nC1\t=C2\nC2\t=C1\nD1\t=IFERROR(1/0,7)\nE1\t=-2^2");
        for want in ["B1\t10", "B2\t3.33", "C1\t#CYCLE!", "D1\t7", "E1\t4"] { assert!(out.contains(want), "{out}"); }
    }
}
