import pytest

from app import create_app


KEY = "test-analytics-key-local-only"


@pytest.fixture
def client():
    return create_app(KEY).test_client()


def test_health_and_required_key(client):
    assert client.get("/health").json == {"status": "UP"}
    assert client.post("/analytics/summary", json={}).status_code == 401


def test_exact_aggregates_and_review_flags(client):
    payment = {"employee_id": 3, "date": "2026-01-01", "amount": "500.00", "method": "CASH"}
    response = client.post("/analytics/summary", headers={"X-Analytics-Key": KEY}, json={
        "attendance": [{"date": "2026-01-01", "workers": 3}, {"date": "2026-01-02", "workers": 2}],
        "expenses": [{"date": "2026-01-01", "wages": 0.1, "payments": 10}, {"date": "2026-01-02", "wages": 0.2, "payments": -10}],
        "payments": [dict(payment, id=1), dict(payment, id=2)],
        "workers": [{"employee_id": 3, "earned": "1.20", "balance": "0.25"},
                    {"employee_id": 4, "earned": "0.00", "balance": "-0.30"}],
        "task_costs": [{"task": "Irrigation", "minutes": 90, "wages": "1.20"}],
    })
    assert response.status_code == 200
    assert response.json["worker_days"] == 5
    assert response.json["wage_paise"] == 30
    assert response.json["payment_paise"] == 0
    assert response.json["outstanding_paise"] == 25
    assert response.json["advance_balance_paise"] == 30
    assert response.json["task_costs"][0]["wage_paise"] == 120
    assert {row["flag"] for row in response.json["anomalies"]} == {"POSSIBLE_DUPLICATE"}


@pytest.mark.parametrize("payload", [None, [], {"attendance": "invalid"}, {"expenses": [{"date": "2026-02-30"}]}])
def test_invalid_inputs_are_rejected(client, payload):
    assert client.post("/analytics/summary", headers={"X-Analytics-Key": KEY}, json=payload).status_code == 400


def test_empty_data(client):
    response = client.post("/analytics/summary", headers={"X-Analytics-Key": KEY}, json={})
    assert response.status_code == 200
    assert response.json["worker_days"] == 0
