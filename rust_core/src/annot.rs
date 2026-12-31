use jni::{objects::{JObject, JString}, sys::jstring, JNIEnv};
use lopdf::{dictionary, Document, Object, ObjectId, Stream, StringFormat};
use serde::{Deserialize, Serialize};

/// pts are x,y pairs in 0..1 of the displayed page, origin top-left. width is a fraction of page width.
#[derive(Serialize, Deserialize, Clone)]
pub struct Annot { id: String, page: u32, kind: String, pts: Vec<f32>, color: u32, opacity: f32, width: f32, text: String, time: i64, #[serde(default)] angle: f32 }
const KEY: &[u8] = b"PolyleafData";
type R<T> = Result<T, Box<dyn std::error::Error>>;

fn num(o: &Object) -> f32 { match o { Object::Integer(i) => *i as f32, Object::Real(r) => *r as f32, _ => 0.0 } }
fn nums(v: &[f32]) -> Object { Object::Array(v.iter().map(|&f| f.into()).collect()) }
fn hex(b: Vec<u8>) -> Object { Object::String(b, StringFormat::Hexadecimal) }
fn utf16(s: &str) -> Object { let mut b = vec![0xFE, 0xFF]; b.extend(s.encode_utf16().flat_map(u16::to_be_bytes)); hex(b) }

fn inherited(d: &Document, mut id: ObjectId, key: &[u8]) -> Option<Object> {
    for _ in 0..32 {
        let dict = d.get_object(id).ok()?.as_dict().ok()?;
        if let Ok(v) = dict.get(key) { return d.dereference(v).ok().map(|x| x.1.clone()); }
        id = dict.get(b"Parent").ok()?.as_reference().ok()?;
    }
    None
}

fn annots(d: &Document, page: ObjectId) -> Vec<Object> {
    let Ok(dict) = d.get_object(page).and_then(|o| o.as_dict()) else { return vec![] };
    let Ok(a) = dict.get(b"Annots") else { return vec![] };
    d.dereference(a).ok().and_then(|x| x.1.as_array().ok().cloned()).unwrap_or_default()
}

fn ours(d: &Document, o: &Object) -> Option<Annot> {
    let dict = d.dereference(o).ok()?.1.as_dict().ok()?;
    match dict.get(KEY).ok()? { Object::String(b, _) => serde_json::from_slice(b).ok(), _ => None }
}

fn open(path: &str) -> R<Document> {
    let d = Document::load(path)?;
    if d.is_encrypted() { return Err("Encrypted PDFs can’t be annotated yet".into()); }
    Ok(d)
}

pub fn load(path: &str) -> R<String> {
    let d = open(path)?;
    let mut out = Vec::new();
    for (n, page) in d.get_pages() {
        for o in annots(&d, page) {
            if let Some(mut a) = ours(&d, &o) { a.page = n - 1; out.push(a); }
            else if let Some(a) = foreign(&d, &o, n - 1, out.len()) { out.push(a); }
        }
    }
    Ok(serde_json::to_string(&out)?)
}

/// Another app's annotation: listed read-only, never rewritten.
fn foreign(d: &Document, o: &Object, page: u32, i: usize) -> Option<Annot> {
    let dict = d.dereference(o).ok()?.1.as_dict().ok()?;
    let sub = match dict.get(b"Subtype").ok()? { Object::Name(n) => String::from_utf8_lossy(n).into_owned(), _ => return None };
    if ["Link", "Popup", "Widget"].contains(&sub.as_str()) { return None; }
    let note = match dict.get(b"Contents") {
        Ok(Object::String(b, _)) if b.starts_with(&[0xFE, 0xFF]) => String::from_utf16_lossy(&b[2..].chunks_exact(2).map(|c| u16::from_be_bytes([c[0], c[1]])).collect::<Vec<_>>()),
        Ok(Object::String(b, _)) => String::from_utf8_lossy(b).into_owned(),
        _ => String::new(),
    };
    Some(Annot { id: format!("ext{i}"), page, kind: "external".into(), pts: vec![], color: 0, opacity: 1.0, width: 0.0, text: format!("{sub} {note}"), time: 0, angle: 0.0 })
}

fn build(d: &mut Document, page: ObjectId, a: &Annot) -> R<ObjectId> {
    let boxed = |key: &[u8]| {
        let v: Vec<f32> = inherited(d, page, key)?.as_array().ok()?.iter().map(num).collect();
        (v.len() == 4).then(|| [v[0].min(v[2]), v[1].min(v[3]), v[0].max(v[2]), v[1].max(v[3])])
    };
    let media = boxed(b"MediaBox").ok_or("page has no size")?;
    let crop = boxed(b"CropBox").unwrap_or(media);
    if a.pts.len() < 4 { return Err("bad annotation".into()); }
    // Readers show the part of CropBox that lies inside MediaBox.
    let (x0, y0, x1, y1) = (crop[0].max(media[0]), crop[1].max(media[1]), crop[2].min(media[2]), crop[3].min(media[3]));
    let rot = inherited(d, page, b"Rotate").map(|o| num(&o) as i32).unwrap_or(0).rem_euclid(360);
    let (mut w, mut h) = (x1 - x0, y1 - y0);
    if rot % 180 != 0 { std::mem::swap(&mut w, &mut h); }
    // local display space (y up) -> PDF user space
    let m = match rot { 90 => [0., 1., -1., 0., x1, y0], 180 => [-1., 0., 0., -1., x1, y1], 270 => [0., -1., 1., 0., x0, y1], _ => [1., 0., 0., 1., x0, y0] };
    let map = |p: (f32, f32)| (m[0] * p.0 + m[2] * p.1 + m[4], m[1] * p.0 + m[3] * p.1 + m[5]);
    let p: Vec<(f32, f32)> = a.pts.chunks_exact(2).map(|c| (c[0] * w, (1.0 - c[1]) * h)).collect();
    let (s, e) = (p[0], p[p.len() - 1]);
    let (l, r) = p.iter().fold((f32::MAX, f32::MIN), |v, q| (v.0.min(q.0), v.1.max(q.0)));
    let (b, t) = p.iter().fold((f32::MAX, f32::MIN), |v, q| (v.0.min(q.1), v.1.max(q.1)));
    let lw = (a.width * w).max(0.5);
    let c = [16, 8, 0].map(|k| ((a.color >> k) & 255) as f32 / 255.0);
    let line = |u: (f32, f32), v: (f32, f32)| format!("{} {} m {} {} l S\n", u.0, u.1, v.0, v.1);
    let rect = format!("{l} {b} {} {} re", r - l, t - b);
    let label = |x: f32, y: f32, size: f32, font: &str| {
        let txt: String = a.text.chars().map(|ch| if ch.is_ascii() && !ch.is_control() { ch } else { '?' }).collect();
        let txt = txt.replace('\\', "\\\\").replace('(', "\\(").replace(')', "\\)");
        format!("BT /{font} {size} Tf {x} {y} Td ({txt}) Tj ET\n")
    };
    let (subtype, draw) = match a.kind.as_str() {
        "highlight" => ("Highlight", format!("{rect} f\n")),
        "underline" => ("Underline", line((l, b), (r, b))),
        "strikeout" => ("StrikeOut", line((l, (b + t) / 2.0), (r, (b + t) / 2.0))),
        "squiggly" => {
            let (mut x, mut up, mut q) = (l, true, format!("{l} {b} m "));
            while x < r { x = (x + lw * 2.0).min(r); q += &format!("{x} {} l ", if up { b + lw * 1.5 } else { b }); up = !up; }
            ("Squiggly", q + "S\n")
        }
        "ink" => {
            let mut q = format!("{} {} m ", s.0, s.1);
            for u in &p[1..] { q += &format!("{} {} l ", u.0, u.1); }
            ("Ink", q + "S\n")
        }
        "line" => ("Line", line(s, e)),
        "arrow" => {
            let an = (e.1 - s.1).atan2(e.0 - s.0);
            let head = |d: f32| (e.0 - lw * 5.0 * (an + d).cos(), e.1 - lw * 5.0 * (an + d).sin());
            ("Line", line(s, e) + &line(e, head(0.5)) + &line(e, head(-0.5)))
        }
        "square" => ("Square", format!("{rect} S\n")),
        "circle" => {
            let (cx, cy, rx, ry) = ((l + r) / 2.0, (b + t) / 2.0, (r - l) / 2.0, (t - b) / 2.0);
            let (kx, ky) = (rx * 0.5523, ry * 0.5523);
            ("Circle", format!("{r} {cy} m {r} {} {} {t} {cx} {t} c {} {t} {l} {} {l} {cy} c {l} {} {} {b} {cx} {b} c {} {b} {r} {} {r} {cy} c S\n",
                cy + ky, cx + kx, cx - kx, cy + ky, cy - ky, cx - kx, cx + kx, cy - ky))
        }
        "note" => ("Text", format!("{rect} f 0 0 0 RG 1 w {rect} S\n")),
        "freetext" => ("FreeText", label(l + 2.0, t - w * 0.025, w * 0.025, "F1")),
        "stamp" => {
            let size = ((t - b) * 0.55).min((r - l) / (a.text.len().max(1) as f32 * 0.72));
            ("Stamp", format!("{rect} S\n") + &label((l + r) / 2.0 - a.text.len() as f32 * size * 0.34, (b + t - size * 0.7) / 2.0, size, "F2"))
        }
        _ => return Err("unknown kind".into()),
    };
    let pad = lw * 6.0;
    let (sn, cs) = if a.kind == "stamp" { (-a.angle.to_radians()).sin_cos() } else { (0.0, 1.0) };
    let (cx, cy) = ((l + r) / 2.0, (b + t) / 2.0);
    let (tx, ty) = (cx - cs * cx + sn * cy, cy - sn * cx - cs * cy);
    let area = [(l - pad, b - pad), (r + pad, b - pad), (l - pad, t + pad), (r + pad, t + pad)]
        .map(|q| map((cs * q.0 - sn * q.1 + tx, sn * q.0 + cs * q.1 + ty)))
        .iter().fold([f32::MAX, f32::MAX, f32::MIN, f32::MIN], |v, q| [v[0].min(q.0), v[1].min(q.1), v[2].max(q.0), v[3].max(q.1)]);
    let content = format!("q /G gs {} cm {cs} {sn} {} {cs} {tx} {ty} cm {} {} {} rg {} {} {} RG {lw} w 1 J 1 j\n{draw}Q", m.map(|v| v.to_string()).join(" "), -sn, c[0], c[1], c[2], c[0], c[1], c[2]);
    let font = |base: &str| dictionary! { "Type" => "Font", "Subtype" => "Type1", "BaseFont" => base, "Encoding" => "WinAnsiEncoding" };
    let blend = if a.kind == "highlight" { "Multiply" } else { "Normal" };
    let ap = d.add_object(Stream::new(dictionary! {
        "Type" => "XObject", "Subtype" => "Form", "BBox" => nums(&area),
        "Resources" => dictionary! {
            "ExtGState" => dictionary! { "G" => dictionary! { "ca" => a.opacity, "CA" => a.opacity, "BM" => blend } },
            "Font" => dictionary! { "F1" => font("Helvetica"), "F2" => font("Helvetica-Bold") },
        },
    }, content.into_bytes()));
    let mut n = dictionary! {
        "Type" => "Annot", "Subtype" => subtype, "Rect" => nums(&area), "P" => page, "F" => 4,
        "C" => nums(&c), "CA" => a.opacity, "NM" => utf16(&a.id), "Contents" => utf16(&a.text),
        "AP" => dictionary! { "N" => ap }, "BS" => dictionary! { "W" => lw },
    };
    n.set(KEY, hex(serde_json::to_vec(a)?));
    let flat = |v: &[(f32, f32)]| v.iter().flat_map(|&q| { let z = map(q); [z.0, z.1] }).collect::<Vec<f32>>();
    match subtype {
        "Highlight" | "Underline" | "StrikeOut" | "Squiggly" => n.set("QuadPoints", nums(&flat(&[(l, t), (r, t), (l, b), (r, b)]))),
        "Ink" => n.set("InkList", Object::Array(vec![nums(&flat(&p))])),
        "Line" => {
            n.set("L", nums(&flat(&[s, e])));
            if a.kind == "arrow" { n.set("LE", vec![Object::Name(b"None".to_vec()), Object::Name(b"OpenArrow".to_vec())]); }
        }
        "FreeText" => n.set("DA", Object::string_literal(format!("/Helv {} Tf {} {} {} rg", w * 0.025, c[0], c[1], c[2]))),
        _ => {}
    }
    Ok(d.add_object(n))
}

/// Replaces Polyleaf's annotations with `json`; annotations made by other apps are kept.
pub fn save(input: &str, output: &str, json: &str) -> R<()> {
    let list: Vec<Annot> = serde_json::from_str(json)?;
    let mut d = open(input)?;
    for (n, page) in d.get_pages() {
        let mut keep = Vec::new();
        for o in annots(&d, page) {
            if ours(&d, &o).is_none() { keep.push(o); } else if let Ok(id) = o.as_reference() { d.objects.remove(&id); }
        }
        for a in list.iter().filter(|a| a.page == n - 1) { keep.push(build(&mut d, page, a)?.into()); }
        d.get_object_mut(page)?.as_dict_mut()?.set("Annots", keep);
    }
    d.save(output)?;
    Ok(())
}

fn text(env: &mut JNIEnv, s: &JString) -> String { env.get_string(s).map(Into::into).unwrap_or_default() }
fn out(env: &mut JNIEnv, s: String) -> jstring { env.new_string(s).map(|j| j.into_raw()).unwrap_or(std::ptr::null_mut()) }

/// Returns a JSON array, or "!message" on failure.
#[no_mangle]
pub extern "system" fn Java_app_polyleaf_Pdf_load<'l>(mut env: JNIEnv<'l>, _o: JObject<'l>, path: JString<'l>) -> jstring {
    let p = text(&mut env, &path);
    let r = std::panic::catch_unwind(|| load(&p).unwrap_or_else(|e| format!("!{e}")));
    out(&mut env, r.unwrap_or_else(|_| "!Damaged PDF".into()))
}

/// Returns "" on success, otherwise the error.
#[no_mangle]
pub extern "system" fn Java_app_polyleaf_Pdf_save<'l>(mut env: JNIEnv<'l>, _o: JObject<'l>, input: JString<'l>, output: JString<'l>, json: JString<'l>) -> jstring {
    let (i, o, j) = (text(&mut env, &input), text(&mut env, &output), text(&mut env, &json));
    let r = std::panic::catch_unwind(|| save(&i, &o, &j).err().map(|e| e.to_string()).unwrap_or_default());
    out(&mut env, r.unwrap_or_else(|_| "Damaged PDF".into()))
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn round_trip_on_rotated_page() {
        let mut d = Document::with_version("1.7");
        let pages = d.new_object_id();
        let page = d.add_object(dictionary! { "Type" => "Page", "Parent" => pages });
        d.objects.insert(pages, Object::Dictionary(dictionary! { "Type" => "Pages", "Kids" => vec![page.into()], "Count" => 1,
            "MediaBox" => nums(&[0., 0., 600., 800.]), "Rotate" => 90 }));
        let theirs = d.add_object(dictionary! { "Type" => "Annot", "Subtype" => "Square", "Contents" => Object::string_literal("theirs") });
        d.get_object_mut(page).unwrap().as_dict_mut().unwrap().set("Annots", vec![theirs.into()]);
        let root = d.add_object(dictionary! { "Type" => "Catalog", "Pages" => pages });
        d.trailer.set("Root", root);
        let dir = std::env::temp_dir();
        let (a, b) = (dir.join("pl_a.pdf"), dir.join("pl_b.pdf"));
        d.save(&a).unwrap();
        let kinds = ["highlight", "underline", "strikeout", "squiggly", "ink", "line", "arrow", "square", "circle", "note", "freetext", "stamp"];
        let list: Vec<Annot> = kinds.iter().map(|k| Annot { id: k.to_string(), page: 0, kind: k.to_string(), pts: vec![0.1, 0.1, 0.4, 0.2],
            color: 0xFF12E06A, opacity: 0.5, width: 0.005, text: "DRAFT (é)".into(), time: 1, angle: 30.0 }).collect();
        let (a, b) = (a.to_str().unwrap(), b.to_str().unwrap());
        save(a, b, &serde_json::to_string(&list).unwrap()).unwrap();
        assert_eq!(serde_json::from_str::<Vec<Annot>>(&load(b).unwrap()).unwrap().len(), 13);
        // Rotated page: display (0.1, 0.1) is PDF (60, 80).
        let saved = Document::load(b).unwrap();
        let quad = annots(&saved, saved.get_pages()[&1]).iter().find_map(|o| saved.dereference(o).ok()?.1.as_dict().ok()?.get(b"QuadPoints").ok()?.as_array().ok().cloned()).unwrap();
        assert!((num(&quad[0]) - 60.0).abs() < 0.01 && (num(&quad[1]) - 80.0).abs() < 0.01, "{quad:?}");
        save(b, a, "[]").unwrap();
        let left = load(a).unwrap();
        assert!(left.contains("theirs") && !left.contains("highlight"), "{left}");
    }
}
