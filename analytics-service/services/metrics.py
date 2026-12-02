from datetime import date, timedelta
from decimal import Decimal

import numpy as np
import pandas as pd


def records(payload, key, limit):
    rows = payload.get(key, [])
    if not isinstance(rows, list) or len(rows) > limit:
        raise ValueError(f"Invalid {key} records.")
    return rows


def date_value(value):
    if not isinstance(value, str) or len(value) != 10:
        raise ValueError("Expected an ISO calendar date.")
    return date.fromisoformat(value).isoformat()


def integer(value, minimum=0):
    if type(value) is not int or not minimum <= value <= 10**12:
        raise ValueError("Expected an integer in range.")
    return value


def paise(value):
    amount = Decimal(str(value)) * 100
    if not amount.is_finite() or amount != amount.to_integral_value() or abs(amount) >= 10**14:
        raise ValueError("Expected a finite rupee amount to two decimals.")
    return int(amount)


def summarize(payload):
    if not isinstance(payload, dict):
        raise ValueError("Expected an object.")
    attendance = pd.DataFrame(
        [(date_value(row["date"]), integer(row["workers"])) for row in records(payload, "attendance", 367)],
        columns=["date", "workers"],
    ).astype({"workers": "int64"}).sort_values("date")
    expenses = pd.DataFrame(
        [(date_value(row["date"]), paise(row["wages"]), paise(row["payments"]))
         for row in records(payload, "expenses", 367)],
        columns=["date", "wage_paise", "payment_paise"],
    ).astype({"wage_paise": "int64", "payment_paise": "int64"}).sort_values("date")
    payments = pd.DataFrame(
        [(integer(row["id"], 1), integer(row["employee_id"], 1), date_value(row["date"]),
          paise(row["amount"]), row["method"]) for row in records(payload, "payments", 5000)],
        columns=["id", "employee_id", "date", "amount_paise", "method"],
    ).astype({"amount_paise": "int64"})
    workers = pd.DataFrame(
        [(integer(row["employee_id"], 1), paise(row["earned"]), paise(row["balance"]))
         for row in records(payload, "workers", 5000)],
        columns=["employee_id", "earned_paise", "balance_paise"],
    ).astype({"earned_paise": "int64", "balance_paise": "int64"})
    task_costs = [
        {"task": row["task"], "minutes": integer(row["minutes"]), "wage_paise": paise(row["wages"])}
        for row in records(payload, "task_costs", 5000)
    ]
    if (attendance["date"].duplicated().any() or expenses["date"].duplicated().any()
            or payments["id"].duplicated().any() or workers["employee_id"].duplicated().any()
            or not payments["method"].isin(["CASH", "UPI", "BANK_TRANSFER"]).all()
            or not payments["amount_paise"].gt(0).all()):
        raise ValueError("Invalid or repeated source records.")
    if payments.empty:
        anomalies = []
    else:
        keys = ["employee_id", "date", "amount_paise", "method"]
        duplicate = payments.duplicated(keys, keep=False)
        median = np.median(payments["amount_paise"].to_numpy())
        unusually_large = (len(payments) >= 5) & (payments["amount_paise"] > median * 3)
        flagged = payments.assign(flag=np.select(
            [duplicate, unusually_large], ["POSSIBLE_DUPLICATE", "UNUSUAL_AMOUNT"], default=""
        ))
        anomalies = flagged.loc[flagged["flag"].ne(""), ["id", "employee_id", "date", "flag"]].to_dict("records")
    grouped = attendance.assign(month=attendance["date"].str[:7]).groupby("month")["workers"].sum()
    days = attendance["date"].map(date.fromisoformat)
    weekly = attendance.assign(week=days.map(lambda day: (day - timedelta(days=day.weekday())).isoformat()))
    return {
        "attendance": attendance.to_dict("records"),
        "expenses": expenses.to_dict("records"),
        "anomalies": anomalies,
        "worker_days": int(attendance["workers"].sum()),
        "weekly_worker_days": weekly.groupby("week")["workers"].sum().to_dict(),
        "monthly_worker_days": grouped.to_dict(),
        "wage_paise": int(expenses["wage_paise"].sum()),
        "payment_paise": int(expenses["payment_paise"].sum()),
        "outstanding_paise": int(workers["balance_paise"].clip(lower=0).sum()),
        "advance_balance_paise": int(-workers["balance_paise"].clip(upper=0).sum()),
        "workers": workers.to_dict("records"),
        "task_costs": task_costs,
    }
