#!/usr/bin/env python3
"""Probe NVIDIA GenAI image models with the org secret.

Prints only model id + HTTP status + finishReason + image size.
Never prints the key. Run via the "Render model probe" workflow
(workflow_dispatch) whenever Render model availability is in doubt.

Findings on 2026-12-26: flux.1-dev/schnell HTTP 410 (end of life
2026-12-06); flux.2-klein-4b and flux-3-image-klein answer HTTP 200
but finishReason CONTENT_FILTERED with a black placeholder for every
harmless prompt (known NVIDIA safety-filter issue since 2026-12-19);
qwen/qwen-image and stabilityai/stable-diffusion-3.5-large HTTP 404.
"""
import base64, json, os, sys, time, urllib.error, urllib.request

KEY = os.environ.get("NVIDIA_API_KEY", "")
if not KEY:
    print("NVIDIA_API_KEY secret missing"); sys.exit(2)

PROMPT = ("Photorealistic architectural render, modern single-storey house "
          "with garden and olive tree, golden hour, architectural photography")
CANDIDATES = [
    ("black-forest-labs/flux.2-klein-4b",
     {"prompt": PROMPT, "width": 1344, "height": 768, "steps": 4, "cfg_scale": 1.0}),
    ("black-forest-labs/flux-3-image-klein",
     {"prompt": PROMPT, "width": 1344, "height": 768, "steps": 20, "cfg_scale": 3.5}),
    ("black-forest-labs/flux.1-dev",
     {"prompt": PROMPT, "width": 768, "height": 768, "steps": 4}),
]

def call(model, body):
    req = urllib.request.Request(
        f"https://ai.api.nvidia.com/v1/genai/{model}",
        data=json.dumps(body).encode(), method="POST",
        headers={"Authorization": f"Bearer {KEY}",
                 "Content-Type": "application/json",
                 "Accept": "application/json"})
    started = time.time()
    try:
        with urllib.request.urlopen(req, timeout=180) as r:
            data = json.loads(r.read().decode("utf-8", "replace"))
            arts = data.get("artifacts") or []
            b64 = arts[0].get("base64", "") if arts else ""
            size = len(base64.b64decode(b64)) if b64 else 0
            finish = arts[0].get("finishReason") if arts else None
            return r.status, f"image_bytes={size} finish={finish}", time.time() - started
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "replace")[:220].replace("\n", " ")
        return e.code, detail, time.time() - started
    except Exception as e:
        return 0, f"{type(e).__name__}: {str(e)[:160]}", time.time() - started

for model, body in CANDIDATES:
    code, info, secs = call(model, body)
    print(f"PROBE {model} HTTP {code} {secs:.1f}s {info}", flush=True)
print("probe done")
