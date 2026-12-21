# Screenshot Organiser — Optional Cloud AI Backend (Phase 6)

Opt-in FastAPI server that enriches screenshots using **extracted OCR text only** (never raw images).

## Run locally
```bash
pip install -r requirements.txt
uvicorn main:app --host 0.0.0.0 --port 8000
```

- Works immediately with zero API keys via the built-in `local-nlp` fallback.
- To enable Gemini enrichment, set `GEMINI_API_KEY` in the server environment before starting `uvicorn` (never hardcode keys in the Android APK).
- From the Android emulator, use `http://10.0.2.2:8000` in **Settings → Optional Cloud AI**.

