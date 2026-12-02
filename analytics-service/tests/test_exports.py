from io import BytesIO
from zipfile import ZipFile

from docx import Document
from openpyxl import load_workbook

from app import create_app


def book(count=3):
    return {
        "language": "en", "organization": "Synthetic Farm", "owner": "test",
        "currency": "INR", "reference": "test-ref", "from": "2026-04-01", "to": "2026-04-30",
        "timezone": "Asia/Kolkata", "generatedAt": "2026-04-30T10:15:00Z",
        "accountingBasis": "Accrual", "filters": {},
        "sections": [{"title": "Cash movements", "columns": ["Date", "Description", "Debit", "Closing balance"],
                      "rows": [["2026-04-30", "=not a formula", 3.25, 100.25] for _ in range(count)], "count": count}],
    }


def test_authentic_formats_from_one_snapshot():
    key = "local-test-statement-export-key"
    client = create_app(key).test_client()
    assert client.post("/exports/pdf", json=book()).status_code == 401
    payload = book()
    payload["sections"][0]["rows"][1][1] = "<script>test</script>"
    response = client.post("/exports/zip", json=payload, headers={"X-Analytics-Key":key})
    assert response.status_code == 200
    with ZipFile(BytesIO(response.data)) as archive:
        assert set(archive.namelist()) == {"AgriLedger_Statement."+kind for kind in ["pdf","xlsx","docx","csv","html"]}
        assert archive.read("AgriLedger_Statement.pdf").startswith(b"%PDF-")
        assert b"&lt;script&gt;" in archive.read("AgriLedger_Statement.html")
        assert b"'=not a formula" in archive.read("AgriLedger_Statement.csv")
        sheet = load_workbook(BytesIO(archive.read("AgriLedger_Statement.xlsx")))["Cash movements"]
        assert sheet["B2"].data_type == "s" and sheet["D2"].value == 100.25 and sheet.max_row == 4
        table = Document(BytesIO(archive.read("AgriLedger_Statement.docx"))).tables[0]
        assert len(table.rows) == 4 and table.cell(1,3).text == "₹100.25"


def test_export_includes_all_rows_in_larger_snapshot():
    key = "local-test-statement-export-key"
    client = create_app(key).test_client()
    payload = book(1500)
    result = client.post("/exports/xlsx", json=payload, headers={"X-Analytics-Key":key})
    assert result.status_code == 200
    sheet = load_workbook(BytesIO(result.data), read_only=True)["Cash movements"]
    assert sheet.max_row == 1501
    pdf = client.post("/exports/pdf",json=payload,headers={"X-Analytics-Key":key})
    assert pdf.status_code == 200 and pdf.data.count(b"/Type /Page") > 10
