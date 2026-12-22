"""
Optional Cloud AI Backend for Screenshot Organiser (Phase 6).
Privacy-first: accepts ONLY extracted OCR text and filenames (never raw images).
Uses Gemini API if GEMINI_API_KEY is set in the environment, else built-in local NLP fallback.
"""

from __future__ import annotations

import json
import math
import os
import re
import urllib.request
from collections import Counter
from typing import List

from fastapi import FastAPI
from pydantic import BaseModel

app = FastAPI(title="Screenshot Organiser Cloud AI", version="1.0.0")

CATEGORIES = [
    "Education", "Programming", "Payments", "Shopping", "Travel",
    "Documents", "Conversations", "Social Media", "Entertainment",
    "Work", "Personal", "Uncategorised",
]

CATEGORY_KEYWORDS = {
    "Payments": ["upi", "paid", "payment", "transaction", "txn", "utr", "gpay", "phonepe", "paytm", "bank", "receipt", "invoice", "₹", "rs.", "inr"],
    "Programming": ["python", "kotlin", "java", "traceback", "exception", "error", "gradle", "git", "github", "def ", "import ", "sql", "api", "json"],
    "Education": ["exam", "timetable", "syllabus", "assignment", "lecture", "notes", "college", "university", "gate", "semester", "homework"],
    "Shopping": ["amazon", "flipkart", "cart", "buy now", "discount", "delivery", "order", "mrp", "price", "laptop", "processor", "ram", "wishlist"],
    "Travel": ["pnr", "irctc", "train", "flight", "boarding", "ticket", "hotel", "booking", "departure", "arrival", "airline", "station", "airport"],
    "Documents": ["certificate", "aadhaar", "pan card", "passport", "license", "application form", "marksheet", "transcript", "resume"],
    "Conversations": ["whatsapp", "last seen", "replied", "forwarded", "chat", "message", "telegram", "gmail", "subject:"],
    "Social Media": ["instagram", "facebook", "twitter", "linkedin", "reels", "followers", "likes", "comments", "post"],
    "Entertainment": ["netflix", "spotify", "youtube", "imdb", "movie", "series", "episode", "album", "song", "cinema"],
    "Work": ["meeting", "agenda", "zoom", "teams", "slack", "sprint", "deadline", "report", "client", "presentation", "salary"],
    "Personal": ["reminder", "todo", "checklist", "idea", "birthday", "grocery", "recipe", "workout", "appointment"],
}


class EnrichRequest(BaseModel):
    ocr_text: str = ""
    display_name: str = ""


class EnrichResponse(BaseModel):
    category: str
    tags: str
    description: str
    extracted_info: str
    provider: str


class SearchItem(BaseModel):
    uri: str
    text: str


class SemanticSearchRequest(BaseModel):
    query: str
    items: List[SearchItem]


def _local_enrich(ocr_text: str, display_name: str) -> EnrichResponse:
    combined = f"{display_name}\n{ocr_text}".lower()
    scores = {}
    tags = []
    for cat, kws in CATEGORY_KEYWORDS.items():
        score = 0
        for kw in kws:
            if kw in combined:
                score += 3 if len(kw) >= 6 else 2
                clean = kw.strip().capitalize()
                if 3 <= len(clean) <= 18 and clean not in tags:
                    tags.append(clean)
        if score:
            scores[cat] = score

    category = max(scores, key=scores.get) if scores else "Uncategorised"

    extracted = []
    m_amt = re.search(r"(?:₹|Rs\.?|INR|\$)\s?[\d,]+(?:\.\d{1,2})?", ocr_text, re.I)
    if m_amt:
        extracted.append(f"Amount: {m_amt.group(0).strip()}")
    m_date = re.search(
        r"\b(?:\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*(?:\s+\d{2,4})?|\d{1,2}[/-]\d{1,2}[/-]\d{2,4})\b",
        ocr_text,
        re.I,
    )
    if m_date:
        extracted.append(f"Date: {m_date.group(0).strip()}")
    m_ref = re.search(r"(?:txn|transaction|utr|pnr|order|ref)\s*(?:id|no\.?|#|:)?\s*[:#-]?\s*([A-Z0-9]{5,24})", ocr_text, re.I)
    if m_ref:
        extracted.append(f"Ref: {m_ref.group(1)}")

    extracted_info = " • ".join(extracted[:4])
    first_line = next((ln.strip()[:90] for ln in ocr_text.splitlines() if len(ln.strip()) >= 6), "")
    if extracted_info:
        description = f"{category} screenshot ({extracted_info})."
    elif first_line:
        description = f'{category} screenshot: "{first_line}"'
    else:
        description = f"{category} screenshot ({display_name})."

    return EnrichResponse(
        category=category,
        tags=", ".join(tags[:5]),
        description=description,
        extracted_info=extracted_info,
        provider="local-nlp",
    )


def _gemini_enrich(api_key: str, ocr_text: str, display_name: str) -> EnrichResponse:
    prompt = (
        "Classify this screenshot from its OCR text only. Return strict JSON with keys: "
        "category (one of " + ", ".join(CATEGORIES) + "), "
        "tags (comma-separated, max 5), "
        "description (1 short sentence), "
        "extracted_info (key details like Amount, Date, Ref ID, Error, or empty string).\n\n"
        f"Filename: {display_name}\nOCR Text:\n{ocr_text[:2500]}"
    )
    url = f"https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key={api_key}"
    body = json.dumps({
        "contents": [{"parts": [{"text": prompt}]}],
        "generationConfig": {"responseMimeType": "application/json"},
    }).encode("utf-8")
    req = urllib.request.Request(url, data=body, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=12) as resp:
        raw = json.loads(resp.read().decode("utf-8"))
    text = raw["candidates"][0]["content"]["parts"][0]["text"]
    parsed = json.loads(text)
    cat = parsed.get("category", "Uncategorised")
    if cat not in CATEGORIES:
        cat = "Uncategorised"
    return EnrichResponse(
        category=cat,
        tags=str(parsed.get("tags", "")),
        description=str(parsed.get("description", "")),
        extracted_info=str(parsed.get("extracted_info", "")),
        provider="gemini",
    )


@app.get("/health")
def health():
    provider = "gemini" if os.getenv("GEMINI_API_KEY") else "local-nlp"
    return {"status": "ok", "provider": provider}


@app.post("/enrich", response_model=EnrichResponse)
def enrich(req: EnrichRequest):
    api_key = os.getenv("GEMINI_API_KEY", "").strip()
    if api_key and req.ocr_text.strip():
        try:
            return _gemini_enrich(api_key, req.ocr_text, req.display_name)
        except Exception:
            pass
    return _local_enrich(req.ocr_text, req.display_name)


def _tokenize(text: str) -> Counter:
    return Counter(re.findall(r"[a-z0-9\u0900-\u097f]{2,}", text.lower().replace("₹", " rupee ")))


def _cosine(a: Counter, b: Counter) -> float:
    if not a or not b:
        return 0.0
    dot = sum(v * b.get(k, 0) for k, v in a.items())
    na = math.sqrt(sum(v * v for v in a.values()))
    nb = math.sqrt(sum(v * v for v in b.values()))
    return dot / (na * nb) if na and nb else 0.0


@app.post("/semantic-search")
def semantic_search(req: SemanticSearchRequest):
    api_key = os.getenv("GEMINI_API_KEY", "").strip()
    if api_key and req.query.strip() and req.items:
        try:
            catalog = "\n".join(
                f"{idx}. [{item.uri}] {item.text[:260].replace(chr(10), ' ')}"
                for idx, item in enumerate(req.items[:60])
            )
            prompt = (
                "You are a multilingual screenshot search assistant. The user query may be in ANY language "
                "(English, Hindi, Hinglish, Tamil, Spanish, etc.). Understand the user's intent and return ONLY "
                "a JSON object: {\"results\": [{\"uri\": \"...\", \"score\": 0.95}]} ranked from most relevant "
                "to least relevant (score 0.0 to 1.0, omit irrelevant items).\n\n"
                f"User query: {req.query}\n\nScreenshots:\n{catalog}"
            )
            url = f"https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key={api_key}"
            body = json.dumps({
                "contents": [{"parts": [{"text": prompt}]}],
                "generationConfig": {"responseMimeType": "application/json"},
            }).encode("utf-8")
            http_req = urllib.request.Request(url, data=body, headers={"Content-Type": "application/json"})
            with urllib.request.urlopen(http_req, timeout=10) as resp:
                raw = json.loads(resp.read().decode("utf-8"))
            parsed = json.loads(raw["candidates"][0]["content"]["parts"][0]["text"])
            valid_uris = {item.uri for item in req.items}
            results = [
                {"uri": r["uri"], "score": round(float(r.get("score", 0.8)), 4)}
                for r in parsed.get("results", [])
                if r.get("uri") in valid_uris and float(r.get("score", 0)) >= 0.25
            ]
            return {"results": results[:30], "provider": "gemini"}
        except Exception:
            pass

    q_vec = _tokenize(req.query)
    scored = []
    for item in req.items:
        score = _cosine(q_vec, _tokenize(item.text))
        if score > 0:
            scored.append({"uri": item.uri, "score": round(score, 4)})
    scored.sort(key=lambda x: x["score"], reverse=True)
    return {"results": scored[:30], "provider": "local-nlp"}

