import hmac
import json
import os
from decimal import Decimal

from flask import Flask, jsonify, request

from services.metrics import summarize


def create_app(secret=None):
    app = Flask(__name__)
    app.config["MAX_CONTENT_LENGTH"] = 2_000_000
    secret = secret if secret is not None else os.environ["ANALYTICS_KEY"]
    if len(secret) < 24:
        raise ValueError("ANALYTICS_KEY must have at least 24 characters.")

    @app.get("/health")
    def health():
        return {"status": "UP"}

    @app.post("/analytics/<view>")
    def analytics(view):
        received = request.headers.get("X-Analytics-Key", "")
        if not hmac.compare_digest(received.encode(), secret.encode()):
            return {"detail": "Unauthorized."}, 401
        if view not in {"summary", "attendance", "expenses", "anomalies"}:
            return {"detail": "Unknown report."}, 404
        if not request.is_json:
            return {"detail": "Send a JSON report request."}, 400
        try:
            data = json.loads(request.get_data(), parse_float=Decimal)
            result = summarize(data)
        except (ValueError, TypeError, KeyError, ArithmeticError):
            return {"detail": "Invalid analytics records."}, 400
        return jsonify(result if view == "summary" else {view: result[view]})

    return app
