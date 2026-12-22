# ScreenSnapy — Gemini Cloud Gateway

Lightweight FastAPI backend that keeps all Gemini API keys off the Android device.
Uses `gemini-3.5-flash-lite` via the official `google-genai` SDK with `store=False` for privacy.

## Setup & Run Locally
```powershell
cd cloud-backend
pip install -r requirements.txt
$env:GEMINI_API_KEY="your-key-here"
uvicorn main:app --host 0.0.0.0 --port 8000
```

## Endpoints
- `GET /health` — Server status, active Gemini model, and daily quota usage.
- `POST /analyze-image` — Analyzes a resized screenshot JPEG with Gemini and returns structured JSON (category, source app, description, extracted info, tags, multilingual keywords).
- `POST /parse-query` — Converts English/Hindi/Hinglish natural-language queries into structured local database filters (no screenshots uploaded during search).

## Connecting from your Android phone
1. Ensure your phone and PC are on the same Wi-Fi (or deploy to Cloud Run/Render).
2. In **ScreenSnapy → Settings**, enable **Cloud Analysis & Smart Search** and set the Server address to `http://<your-pc-ip>:8000` (or `http://10.0.2.2:8000` on an emulator).
