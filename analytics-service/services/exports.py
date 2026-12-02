import csv
from datetime import date
from decimal import Decimal
from html import escape
from io import BytesIO, StringIO
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

from docx import Document
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm
from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
from openpyxl.utils import get_column_letter
from reportlab.lib import colors
from reportlab.lib.enums import TA_RIGHT
from reportlab.lib.pagesizes import A4, landscape
from reportlab.lib.styles import ParagraphStyle
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.platypus import LongTable, Paragraph, SimpleDocTemplate, Spacer, TableStyle

MIME = {
    "pdf": "application/pdf",
    "xlsx": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "docx": "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "csv": "text/csv",
    "html": "text/html",
    "zip": "application/zip",
}
MONEY_COLUMNS = ("amount", "debit", "credit", "cash", "profit", "expense", "income",
                 "balance", "value", "money", "movement", "wages", "paid", "adjustments",
                 "cost", "assets", "liabilities", "equity", "earnings", "advance", "withdrawal", "deposit", "budget")
KN = {
    "AgriLedger statement": "ಅಗ್ರಿಲೆಡ್ಜರ್ ಲೆಕ್ಕಪತ್ರ", "Organization": "ಸಂಸ್ಥೆ", "Period": "ಅವಧಿ",
    "Owner": "ಮಾಲೀಕರು", "Currency": "ಕರೆನ್ಸಿ", "Reference": "ಉಲ್ಲೇಖ", "Generated at": "ತಯಾರಿಸಿದ ಸಮಯ",
    "Time zone": "ಸಮಯ ವಲಯ", "Accounting basis": "ಲೆಕ್ಕಪತ್ರದ ಆಧಾರ", "Metadata": "ವಿವರಗಳು",
    "Date": "ದಿನಾಂಕ", "Worker": "ಕಾರ್ಮಿಕ", "Item": "ವಸ್ತು", "Warehouse": "ಗೋದಾಮು", "Account": "ಖಾತೆ",
    "Opening balance": "ಆರಂಭಿಕ ಬಾಕಿ", "Closing balance": "ಅಂತಿಮ ಬಾಕಿ", "Running balance": "ಚಾಲ್ತಿ ಬಾಕಿ",
    "Labour": "ಕಾರ್ಮಿಕರು", "Expense": "ವೆಚ್ಚ", "Income": "ಆದಾಯ", "Debit": "ಖರ್ಚು", "Credit": "ಜಮಾ",
    "Description": "ವಿವರಣೆ", "Type": "ವಿಧ", "Quantity": "ಪ್ರಮಾಣ", "Value": "ಮೌಲ್ಯ",
    "Worker ledger": "ಕಾರ್ಮಿಕರ ಲೆಕ್ಕ", "Stock movements": "ದಾಸ್ತಾನು ಚಲನೆಗಳು",
}

def label(book, key):
    return KN.get(key, key) if book["language"] == "kn" else key


def metadata(book):
    rows = [
        ("Organization", book["organization"]),
        ("Owner", book["owner"]),
        ("Period", f"{book['from']} – {book['to']}"),
        ("Currency", book["currency"]),
        ("Time zone", book["timezone"]),
        ("Accounting basis", book["accountingBasis"]),
        ("Generated at", book["generatedAt"]),
        ("Reference", book["reference"]),
    ]
    return [(label(book, key), value) for key, value in rows + list(book["filters"].items())]


def validate(book):
    if not isinstance(book, dict) or book.get("language") not in {"en", "kn"}:
        raise ValueError("Invalid statement metadata.")
    fields = ["organization", "owner", "currency", "from", "to", "timezone", "accountingBasis", "generatedAt", "reference"]
    if any(not isinstance(book[field], str) or len(book[field]) > 600 for field in fields):
        raise ValueError("Invalid statement metadata.")
    if not isinstance(book["filters"], dict) or len(book["filters"]) > 12:
        raise ValueError("Invalid filters.")
    if not all(isinstance(key, str) and isinstance(value, str) and len(value) <= 250 for key, value in book["filters"].items()):
        raise ValueError("Invalid filter values.")
    sections = book["sections"]
    if not isinstance(sections, list) or not 1 <= len(sections) <= 40:
        raise ValueError("Invalid statement sections.")
    size = 0
    for section in sections:
        columns, rows = section["columns"], section["rows"]
        if not isinstance(section["title"], str) or not 1 <= len(columns) <= 12 or len(rows) != section["count"]:
            raise ValueError("Invalid section layout.")
        if not all(isinstance(column, str) for column in columns):
            raise ValueError("Invalid column labels.")
        size += len(rows)
        if size > 10_000 or any(len(row) != len(columns) or any(
                not isinstance(value, (str, int, Decimal, type(None))) or isinstance(value, str) and len(value) > 1500
                for value in row) for row in rows):
            raise ValueError("Invalid statement data.")


def display(value):
    if value is None:
        return "—"
    if isinstance(value, bool):
        return "Yes" if value else "No"
    return str(value)


def money_column(column):
    if column in {"Opening quantity", "Closing quantity", "Running quantity", "Margin percent", "Paid minutes", "Measured value"}:
        return False
    return any(word in column.lower() for word in MONEY_COLUMNS)


def formatted(value, column, currency):
    if isinstance(value, (Decimal, int)) and not isinstance(value, bool) and money_column(column):
        return f"{'₹' if currency == 'INR' else currency + ' '}{value:,.2f}"
    return display(value)


def safe_csv(value):
    text = display(value) if value is not None else ""
    if isinstance(value, str) and value.lstrip().startswith(("=", "+", "-", "@")):
        return "'" + text
    return text


def csv_export(book):
    stream = StringIO(newline="")
    out = csv.writer(stream)
    out.writerow([label(book, "AgriLedger statement")])
    out.writerows([[safe_csv(cell) for cell in row] for row in metadata(book)])
    for section in book["sections"]:
        out.writerow([])
        out.writerow([label(book, section["title"])])
        out.writerow([label(book, column) for column in section["columns"]])
        out.writerows([[safe_csv(cell) for cell in row] for row in section["rows"]])
    return stream.getvalue().encode("utf-8-sig")


def xlsx_export(book):
    workbook = Workbook()
    summary = workbook.active
    summary.title = "Statement"
    summary.append([label(book, "AgriLedger statement")])
    for key, value in metadata(book):
        summary.append([key, value])
        summary.cell(summary.max_row, 2).data_type = "s"
    summary.column_dimensions["A"].width = 25
    summary.column_dimensions["B"].width = 64
    for section in book["sections"]:
        sheet = workbook.create_sheet(section["title"][:31])
        columns = section["columns"]
        sheet.append([label(book, column) for column in columns])
        for row_index, row in enumerate(section["rows"], 2):
            for index, (column, value) in enumerate(zip(columns, row), 1):
                if (column == "Date" or column.endswith(" date")) and isinstance(value, str):
                    value = date.fromisoformat(value)
                cell = sheet.cell(row_index, index, value)
                if isinstance(value, str):
                    cell.data_type = "s"
                    cell.alignment = Alignment(wrap_text=True, vertical="top")
                elif isinstance(value, date):
                    cell.number_format = "dd-mm-yyyy"
                elif isinstance(value, (int, Decimal)) and not isinstance(value, bool) and money_column(column):
                    cell.number_format = '"₹"#,##0.00;[Red]-"₹"#,##0.00' if book["currency"] == "INR" else "#,##0.00"
        for index, header in enumerate(sheet[1], 1):
            header.font = Font(bold=True, color="FFFFFF")
            header.fill = PatternFill("solid", fgColor="15382B")
            header.alignment = Alignment(wrap_text=True)
            cells = sheet.iter_cols(min_col=index, max_col=index)
            longest = max((len(str(cell.value)) for cell in next(cells) if cell.value is not None), default=0)
            sheet.column_dimensions[get_column_letter(index)].width = min(55, max(15, longest + 2))
        sheet.row_dimensions[1].height = 30
        sheet.freeze_panes = "A2"
        sheet.auto_filter.ref = sheet.dimensions
        sheet.print_title_rows = "1:1"
        sheet.page_setup.orientation = "landscape"
        sheet.page_setup.paperSize = sheet.PAPERSIZE_A4
    target = BytesIO()
    workbook.save(target)
    return target.getvalue()


def docx_export(book):
    document = Document()
    page = document.sections[0]
    page.page_height, page.page_width = Cm(21), Cm(29.7)
    page.left_margin = page.right_margin = Cm(1.4)
    document.add_heading(label(book, "AgriLedger statement"), 0)
    for field, value in metadata(book):
        document.add_paragraph(f"{field} · {value}")
    for section in book["sections"]:
        document.add_heading(label(book, section["title"]), level=1)
        columns = section["columns"]
        table = document.add_table(rows=1, cols=len(columns))
        table.style = "Table Grid"
        table.rows[0]._tr.get_or_add_trPr().append(OxmlElement("w:tblHeader"))
        for cell, title in zip(table.rows[0].cells, columns):
            cell.paragraphs[0].add_run(label(book, title)).bold = True
        for row in section["rows"]:
            for cell, value, column in zip(table.add_row().cells, row, columns):
                cell.text = formatted(value, column, book["currency"])
    footer = page.footer.paragraphs[0]
    footer.add_run("AgriLedger · " + book["reference"] + " · ")
    field = OxmlElement("w:fldSimple")
    field.set(qn("w:instr"), "PAGE")
    footer._p.append(field)
    target = BytesIO()
    document.save(target)
    return target.getvalue()


def pdf_font():
    if "AgriLedger" not in pdfmetrics.getRegisteredFontNames():
        for location in (
                "/usr/share/fonts/truetype/noto/NotoSansKannada-Regular.ttf",
                "C:/Windows/Fonts/Nirmala.ttf",
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"):
            if Path(location).is_file():
                pdfmetrics.registerFont(TTFont("AgriLedger", location))
                break
    return "AgriLedger" if "AgriLedger" in pdfmetrics.getRegisteredFontNames() else "Helvetica"


def pdf_export(book):
    target = BytesIO()
    pagesize = landscape(A4)
    report = SimpleDocTemplate(target, pagesize=pagesize, rightMargin=30, leftMargin=30,
                               topMargin=28, bottomMargin=35, title=label(book, "AgriLedger statement"))
    font = pdf_font()
    body = ParagraphStyle("entry", fontName=font, fontSize=8, leading=11, splitLongWords=True, shaping=True)
    numeric = ParagraphStyle("amount", parent=body, alignment=TA_RIGHT)
    header = ParagraphStyle("header", parent=body, textColor=colors.white, leading=11)
    title = ParagraphStyle("title", parent=body, fontSize=13, leading=18, textColor=colors.HexColor("#15382b"))
    def paragraph(value, style):
        return Paragraph(escape(value).replace("\n", "<br/>"), style)
    parts = [paragraph(label(book, "AgriLedger statement"), title)] + [
        paragraph(f"{key} · {value}", body) for key, value in metadata(book)
    ]
    for section in book["sections"]:
        parts += [Spacer(1, 12), paragraph(label(book, section["title"]), title)]
        columns = section["columns"]
        if not section["rows"]:
            parts.append(paragraph("No transactions for this selection.", body))
            continue
        rows = [[paragraph(label(book, column), header) for column in columns]]
        rows.extend([[paragraph(formatted(value, column, book["currency"]), numeric if money_column(column) else body)
                      for value, column in zip(row, columns)] for row in section["rows"]])
        weights = [1.55 if column in {"Description", "Reason", "Worker", "Item", "Account"} else 1 for column in columns]
        table = LongTable(rows, colWidths=[(pagesize[0]-60)*weight/sum(weights) for weight in weights],
                          repeatRows=1, hAlign="LEFT")
        table.setStyle(TableStyle([
            ("BACKGROUND", (0,0), (-1,0), colors.HexColor("#15382b")),
            ("ROWBACKGROUNDS", (0,1), (-1,-1), [colors.white, colors.HexColor("#eef4ef")]),
            ("VALIGN", (0,0), (-1,-1), "TOP"),
            ("LINEBELOW", (0,-1), (-1,-1), .35, colors.HexColor("#b9c7bd")),
        ]))
        parts.append(table)
    def footer(canvas, page):
        canvas.setFont(font, 7)
        canvas.drawString(30, 18, f"AgriLedger · {book['reference']} · {book['generatedAt']}")
        canvas.drawRightString(pagesize[0]-30, 18, str(page.page))
    report.build(parts, onFirstPage=footer, onLaterPages=footer)
    return target.getvalue()


def html_export(book):
    title = escape(label(book, "AgriLedger statement"))
    content = [f'<!doctype html><html lang="{book["language"]}"><meta charset="utf-8"><title>{title}</title>',
        "<style>body{font:14px system-ui;color:#15382b;margin:2rem}table{width:100%;border-collapse:collapse}td,th{padding:.4rem;border:1px solid #dbe5df;text-align:left}thead{display:table-header-group;background:#e5efe8}tr{break-inside:avoid}@page{size:A4 landscape}</style>",
        f"<h1>{title}</h1>", "<dl>"]
    content += [f"<dt>{escape(key)}</dt><dd>{escape(value)}</dd>" for key, value in metadata(book)]
    content.append("</dl>")
    for section in book["sections"]:
        content += [f"<h2>{escape(label(book, section['title']))}</h2><table><thead><tr>"]
        content += [f"<th scope='col'>{escape(label(book, column))}</th>" for column in section["columns"]]
        content.append("</tr></thead><tbody>")
        for row in section["rows"]:
            content += ["<tr>"] + [f"<td>{escape(formatted(value,column,book['currency']))}</td>"
                                     for value,column in zip(row,section["columns"])] + ["</tr>"]
        content.append("</tbody></table>")
    return ("".join(content) + "</html>").encode("utf-8")


def export(book, extension):
    validate(book)
    formats = {"pdf":pdf_export, "xlsx":xlsx_export, "docx":docx_export, "csv":csv_export, "html":html_export}
    if extension != "zip":
        return formats[extension](book)
    target = BytesIO()
    with ZipFile(target, "w", ZIP_DEFLATED) as archive:
        for kind, render in formats.items():
            archive.writestr("AgriLedger_Statement." + kind, render(book))
    return target.getvalue()
