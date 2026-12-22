"""
ScreenSnapy Secure Gemini Cloud Gateway (FastAPI + official google-genai SDK).
- Keeps all Gemini API keys strictly on the backend (never in the Android APK).
- Uses configurable lightweight Gemini model (default: gemini-3.5-flash-lite) with store=False for privacy.
- Supports primary + optional backup provider configuration, daily quota cap, and SHA-256 deduplication.
- Never uploads the full screenshot library during SmartSearch: /parse-query converts natural-language
  English/Hindi/Hinglish queries into structured filters executed locally in Android Room SQLite.
"""

from __future__ import annotations

import datetime
import hashlib
import json
import os
import pathlib
import re
import time
from typing import List, Optional

from fastapi import FastAPI, Header, HTTPException
from pydantic import BaseModel, Field

# Auto-load local cloud-backend/.env (git-ignored) without extra dependencies
_env_file = pathlib.Path(__file__).with_name(".env")
if _env_file.exists():
    for _line in _env_file.read_text(encoding="utf-8").splitlines():
        _line = _line.strip()
        if _line and not _line.startswith("#") and "=" in _line:
            _k, _v = _line.split("=", 1)
            os.environ.setdefault(_k.strip(), _v.strip().strip('"').strip("'"))

try:
    from google import genai
except ImportError:
    genai = None  # Allows local-fallback operation if google-genai isn't installed yet

app = FastAPI(title="ScreenSnapy Gemini Gateway", version="2.0.0")

APP_ENV = os.getenv("APP_ENV", "dev").strip().lower()

CATEGORIES = [
    "Shopping", "Education", "Social Media", "Payments", "Travel",
    "Programming", "Documents", "Conversations", "Entertainment",
    "Work", "Personal", "Uncategorised",
]

DEFAULT_MODEL = os.getenv("GEMINI_MODEL", "gemini-3.5-flash-lite").strip() or "gemini-3.5-flash-lite"
BACKUP_MODEL = os.getenv("GEMINI_BACKUP_MODEL", "gemini-3.1-flash-lite").strip() or "gemini-3.1-flash-lite"
MAX_DAILY_REQUESTS = int(os.getenv("MAX_DAILY_REQUESTS", "0"))  # 0 = unlimited (uses full Gemini API quota)
GATEWAY_TOKEN = os.getenv("GATEWAY_API_TOKEN", "").strip()

# In-memory daily quota counter and SHA-256 dedup cache
_quota_day = datetime.date.today().isoformat()
_quota_used = 0
_analysis_cache: dict[str, "AnalyzeImageResponse"] = {}


# --- Pydantic Schemas (used for Gemini Structured Output + FastAPI) ---

class GeminiImageAnalysisSchema(BaseModel):
    category: str = Field(description="One primary category from the allowed list.")
    source_app: str = Field(default="", description="Source app if visible (e.g. Amazon, Instagram, WhatsApp, GPay, IRCTC), else empty.")
    content_type: str = Field(default="General", description="Content type (Product Listing, Educational Post, Advertisement, Receipt, Ticket, Code Snippet, Chat, Document, General).")
    confidence: float = Field(description="Confidence from 0.0 to 1.0.")
    needs_review: bool = Field(description="True if uncertain or ambiguous.")
    description: str = Field(description="Short 1-sentence plain-language description of what the screenshot shows.")
    tags: List[str] = Field(default_factory=list, description="Up to 6 relevant tags/topics.")
    extracted_info: str = Field(default="", description="Concise key facts visible in the image (e.g. product, brand, price, discount, amount, date, ref ID, destination, language/error). Do NOT invent missing details.")
    ocr_text: str = Field(default="", description="Key readable text visible in the screenshot.")
    search_keywords: List[str] = Field(default_factory=list, description="Multilingual search keywords (English + Hindi/Hinglish equivalents if relevant) to help find this image later.")


class AnalyzeImageRequest(BaseModel):
    image_base64: str
    mime_type: str = "image/jpeg"
    display_name: str = ""
    sha256: str = ""
    ocr_hint: str = ""


class AnalyzeImageResponse(BaseModel):
    category: str
    source_app: str
    content_type: str
    confidence: float
    needs_review: bool
    description: str
    tags: str
    extracted_info: str
    ocr_text: str
    search_keywords: str
    model_version: str
    provider: str


class ParsedQueryFilters(BaseModel):
    categories: List[str] = Field(default_factory=list, description="Matching categories from the 12 allowed categories, if implied.")
    keywords: List[str] = Field(default_factory=list, description="Core English + Hindi/Hinglish search terms, visual attributes (e.g. blue, laptop), brands, or topics.")
    source_app: Optional[str] = Field(default=None, description="Source app if specifically mentioned, else null.")
    max_price: Optional[float] = Field(default=None, description="Maximum price/amount if query mentions 'under'/'below', else null.")
    min_price: Optional[float] = Field(default=None, description="Minimum price/amount if mentioned, else null.")
    date_range_days: Optional[int] = Field(default=None, description="Recency window in days if query mentions 'today'(1), 'yesterday'(2), 'last week'(7), 'this month'(30), else null.")


class ParseQueryRequest(BaseModel):
    query: str


class ParseQueryResponse(BaseModel):
    categories: List[str]
    keywords: List[str]
    source_app: Optional[str] = None
    max_price: Optional[float] = None
    min_price: Optional[float] = None
    date_range_days: Optional[int] = None
    provider: str
    model_version: str


# --- Quota, Auth & Client Helpers ---

def _check_auth(x_gateway_token: Optional[str]):
    if GATEWAY_TOKEN and (x_gateway_token or "").strip() != GATEWAY_TOKEN:
        raise HTTPException(status_code=401, detail="Invalid gateway token")


def _consume_quota():
    global _quota_day, _quota_used
    today = datetime.date.today().isoformat()
    if today != _quota_day:
        _quota_day = today
        _quota_used = 0
    if MAX_DAILY_REQUESTS > 0 and _quota_used >= MAX_DAILY_REQUESTS:
        raise HTTPException(status_code=429, detail=f"Daily budget limit reached ({MAX_DAILY_REQUESTS} requests)")
    _quota_used += 1


def _get_provider_configs(workload: str) -> list[tuple[str, str]]:
    """
    Separates Gemini credentials by workload ('search' vs 'image') with optional backup failover
    for transient server outages (5xx). Quota/rate-limit (429) responses stop cleanly instead
    of rotating keys to bypass free-tier limits.
    """
    configs: list[tuple[str, str]] = []
    if workload == "search":
        primary = (os.getenv("GEMINI_SEARCH_API_KEY") or os.getenv("GEMINI_API_KEY") or "").strip()
        backup = (os.getenv("GEMINI_SEARCH_BACKUP_API_KEY") or "").strip()
    else:
        primary = (os.getenv("GEMINI_IMAGE_API_KEY") or os.getenv("GEMINI_API_KEY") or "").strip()
        backup = (os.getenv("GEMINI_IMAGE_BACKUP_API_KEY") or os.getenv("GEMINI_BACKUP_API_KEY") or "").strip()

    if primary and not primary.startswith("your_"):
        configs.append((primary, DEFAULT_MODEL))
    if backup and not backup.startswith("your_") and backup != primary:
        configs.append((backup, BACKUP_MODEL))
    return configs


def _call_gemini_structured(input_payload, schema_cls: type[BaseModel], workload: str) -> tuple[BaseModel, str]:
    if genai is None:
        raise RuntimeError("google-genai SDK is not installed")
    providers = _get_provider_configs(workload)
    if not providers:
        raise RuntimeError(f"Gemini API key for '{workload}' is not configured")

    last_err: Optional[Exception] = None
    for api_key, model_name in providers:
        client = genai.Client(api_key=api_key)
        for attempt in range(2):
            try:
                interaction = client.interactions.create(
                    model=model_name,
                    input=input_payload,
                    response_format=schema_cls.model_json_schema(),
                    store=False,  # Privacy-first: do not retain user screenshots on Gemini servers
                )
                raw_text = (interaction.output_text or "").strip()
                parsed = schema_cls.model_validate_json(raw_text)
                return parsed, model_name
            except Exception as exc:
                last_err = exc
                msg = str(exc).lower()
                # Stop immediately on quota/rate-limit errors; do not rotate keys to bypass limits
                if "429" in msg or "quota" in msg or "resource_exhausted" in msg:
                    raise HTTPException(status_code=429, detail="Gemini quota/rate limit reached")
                if attempt == 0 and ("503" in msg or "500" in msg or "timeout" in msg or "temporarily" in msg):
                    time.sleep(1.5)
                    continue
                break
    raise RuntimeError(f"Gemini request failed: {last_err}")


def _local_parse_query(query: str) -> ParseQueryResponse:
    q = query.lower()
    cats = []
    if any(w in q for w in ["pay", "upi", "₹", "rs", "rupee", "bhugtan", "paise", "receipt"]):
        cats.append("Payments")
    if any(w in q for w in ["laptop", "phone", "buy", "shop", "amazon", "flipkart", "price", "kharidna"]):
        cats.append("Shopping")
    if any(w in q for w in ["exam", "timetable", "notes", "college", "study", "padhai", "pariksha"]):
        cats.append("Education")
    if any(w in q for w in ["python", "sql", "code", "error", "kotlin", "java", "bug"]):
        cats.append("Programming")
    if any(w in q for w in ["train", "flight", "ticket", "hotel", "pnr", "rail", "yatra"]):
        cats.append("Travel")

    max_price = None
    m_max = re.search(r"(?:under|below|less than|<)\s*(?:₹|rs\.?|inr|\$)?\s*([\d,]+)", q)
    if m_max:
        max_price = float(m_max.group(1).replace(",", ""))

    days = None
    if "today" in q or "aaj" in q:
        days = 1
    elif "yesterday" in q or "kal" in q:
        days = 2
    elif "last week" in q or "this week" in q:
        days = 7
    elif "last month" in q or "this month" in q:
        days = 30

    kws = [t for t in re.findall(r"[a-z0-9\u0900-\u097f]{2,}", q.replace("₹", " rupee ")) if t not in {"find", "show", "my", "the", "screenshot", "screenshots", "of", "for", "me"}]
    return ParseQueryResponse(
        categories=cats,
        keywords=kws[:12],
        max_price=max_price,
        date_range_days=days,
        provider="local-fallback",
        model_version="local-fallback",
    )


# --- Endpoints ---

@app.get("/health")
def health(x_gateway_token: Optional[str] = Header(default=None)):
    _check_auth(x_gateway_token)
    has_gemini = bool(_get_provider_configs("image") or _get_provider_configs("search")) and genai is not None
    return {
        "status": "ok",
        "provider": "gemini" if has_gemini else "local-fallback",
        "model": DEFAULT_MODEL if has_gemini else "local-fallback",
        "quota_used": _quota_used,
        "quota_limit": MAX_DAILY_REQUESTS if MAX_DAILY_REQUESTS > 0 else "unlimited",
    }


@app.post("/analyze-image", response_model=AnalyzeImageResponse)
def analyze_image(req: AnalyzeImageRequest, x_gateway_token: Optional[str] = Header(default=None)):
    _check_auth(x_gateway_token)

    cache_key = req.sha256.strip() or hashlib.sha256(req.image_base64.encode("utf-8")).hexdigest()
    if cache_key in _analysis_cache:
        return _analysis_cache[cache_key]

    _consume_quota()

    prompt = (
        "Analyze this smartphone screenshot carefully and return structured JSON.\n"
        f"Allowed primary categories: {', '.join(CATEGORIES)}.\n"
        "Rules:\n"
        "1. Classify by the screenshot's ACTUAL PURPOSE, not just its app (e.g., an educational Instagram post is 'Education' with source_app='Instagram'; an Instagram shopping ad is 'Shopping' with source_app='Instagram'; an Amazon laptop is 'Shopping' with source_app='Amazon').\n"
        "2. If uncertain, set category='Uncategorised' and needs_review=true.\n"
        "3. Extract ONLY information visibly present (product, brand, price, discount, amount, date, ref ID, destination, language/error, document type). NEVER invent missing details.\n"
        "4. Include helpful search_keywords in English (and Hindi/Hinglish equivalents if applicable) including visual details like colors or objects (e.g. 'blue laptop').\n"
        f"Filename: {req.display_name}\n"
        + (f"Quick text hint: {req.ocr_hint[:500]}\n" if req.ocr_hint.strip() else "")
    )

    input_payload = [
        {"type": "text", "text": prompt},
        {"type": "image", "data": req.image_base64, "mime_type": req.mime_type},
    ]

    parsed, used_model = _call_gemini_structured(input_payload, GeminiImageAnalysisSchema, workload="image")
    assert isinstance(parsed, GeminiImageAnalysisSchema)

    category = parsed.category if parsed.category in CATEGORIES else "Uncategorised"
    needs_review = parsed.needs_review or category == "Uncategorised" or parsed.confidence < 0.45

    response = AnalyzeImageResponse(
        category=category,
        source_app=parsed.source_app.strip(),
        content_type=parsed.content_type.strip() or "General",
        confidence=max(0.0, min(1.0, float(parsed.confidence))),
        needs_review=needs_review,
        description=parsed.description.strip(),
        tags=", ".join(t.strip() for t in parsed.tags[:6] if t.strip()),
        extracted_info=parsed.extracted_info.strip(),
        ocr_text=parsed.ocr_text.strip() or req.ocr_hint.strip(),
        search_keywords=", ".join(k.strip() for k in parsed.search_keywords[:12] if k.strip()),
        model_version=used_model,
        provider="gemini",
    )
    _analysis_cache[cache_key] = response
    return response


@app.post("/parse-query", response_model=ParseQueryResponse)
def parse_query(req: ParseQueryRequest, x_gateway_token: Optional[str] = Header(default=None)):
    _check_auth(x_gateway_token)
    if not req.query.strip():
        return ParseQueryResponse(categories=[], keywords=[], provider="local-fallback", model_version="local-fallback")

    if not _get_provider_configs("search") or genai is None:
        return _local_parse_query(req.query)

    _consume_quota()
    prompt = (
        "Convert this user screenshot search query (may be in English, Hindi, Hinglish, or any language) "
        "into structured local database search filters.\n"
        f"Allowed categories: {', '.join(CATEGORIES)}.\n"
        "Include translated English keywords AND original terms in 'keywords' so local search finds matching screenshots.\n"
        f"Query: {req.query}"
    )
    try:
        parsed, used_model = _call_gemini_structured(prompt, ParsedQueryFilters, workload="search")
        assert isinstance(parsed, ParsedQueryFilters)
        valid_cats = [c for c in parsed.categories if c in CATEGORIES]
        return ParseQueryResponse(
            categories=valid_cats,
            keywords=[k.strip() for k in parsed.keywords if k.strip()][:15],
            source_app=parsed.source_app.strip() if parsed.source_app else None,
            max_price=parsed.max_price,
            min_price=parsed.min_price,
            date_range_days=parsed.date_range_days,
            provider="gemini",
            model_version=used_model,
        )
    except Exception:
        return _local_parse_query(req.query)
