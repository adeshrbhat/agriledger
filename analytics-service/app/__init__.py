import hmac
import json
import os
from decimal import Decimal

from flask import Flask, Response, jsonify, request

from services.exports import MIME, export
from services.metrics import summarize


def create_app(secret=None):
    app = Flask(__name__)
    app.config["MAX_CONTENT_LENGTH"] = 16_000_000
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
            request.max_content_length = 2_000_000
            data = json.loads(request.get_data(), parse_float=Decimal)
            result = summarize(data)
        except (ValueError, TypeError, KeyError, ArithmeticError):
            return {"detail": "Invalid analytics records."}, 400
        return jsonify(result if view == "summary" else {view: result[view]})

    @app.post("/exports/<extension>")
    def statement(extension):
        received = request.headers.get("X-Analytics-Key", "")
        if not hmac.compare_digest(received.encode(), secret.encode()):
            return {"detail": "Unauthorized."}, 401
        if extension not in MIME:
            return {"detail": "Unknown format."}, 404
        if not request.is_json:
            return {"detail": "Send a JSON statement."}, 400
        try:
            book = json.loads(request.get_data(), parse_float=Decimal)
            return Response(export(book, extension), mimetype=MIME[extension], headers={"Cache-Control":"no-store"})
        except (ValueError, TypeError, KeyError, ArithmeticError):
            return {"detail": "Invalid statement."}, 400

    return app
