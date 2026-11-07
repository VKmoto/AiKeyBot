"""Минимальный Markdown → HTML для страницы инструкции.

Своего рендерера хватает, чтобы не тащить зависимость ради одного документа:
поддерживаются заголовки, списки, таблицы, блоки кода, цитаты, ссылки, жирный
текст и инлайн-код. Входной текст — наш собственный MANUAL.md, но HTML всё равно
экранируется: если в документацию попадёт «<script>», он останется текстом.
"""
from __future__ import annotations

import html
import re

_LINK = re.compile(r"\[([^\]]+)\]\(([^)\s]+)\)")
_BOLD = re.compile(r"\*\*([^*]+)\*\*")
_CODE = re.compile(r"`([^`]+)`")
_TABLE_SEPARATOR = re.compile(r"^\|?\s*:?-{3,}")


def anchor(title: str) -> str:
    """Якорь заголовка: тот же алгоритм используют страница и оглавление."""
    cleaned = re.sub(r"[^\w\- ]", "", title.lower()).strip().replace(" ", "-")
    return cleaned or "section"


def toc(text: str, level: int = 2) -> list[tuple[str, str]]:
    """Заголовки указанного уровня в виде (название, якорь) для оглавления."""
    prefix = "#" * level + " "
    items: list[tuple[str, str]] = []
    for line in text.splitlines():
        stripped = line.strip()
        if not stripped.startswith(prefix) or stripped.startswith(prefix + "#"):
            continue
        title = stripped[len(prefix):].strip()
        if title:
            items.append((title, anchor(title)))
    return items


def _inline(text: str) -> str:
    text = _CODE.sub(r"<code>\1</code>", text)
    text = _BOLD.sub(r"<strong>\1</strong>", text)
    text = _LINK.sub(
        lambda match: f'<a href="{html.escape(match.group(2), quote=True)}">{match.group(1)}</a>',
        text,
    )
    return text


def _table(lines: list[str], start: int) -> tuple[str, int]:
    """Собирает таблицу, начиная со строки-заголовка."""
    rows: list[list[str]] = []
    index = start
    while index < len(lines) and lines[index].lstrip().startswith("|"):
        cells = [cell.strip() for cell in lines[index].strip().strip("|").split("|")]
        rows.append(cells)
        index += 1

    if len(rows) < 2:
        return "", start

    header, _, body = rows[0], rows[1], rows[2:]
    parts = ["<div class=\"table-wrap\"><table><thead><tr>"]
    parts.extend(f"<th>{_inline(cell)}</th>" for cell in header)
    parts.append("</tr></thead><tbody>")
    for row in body:
        parts.append("<tr>" + "".join(f"<td>{_inline(cell)}</td>" for cell in row) + "</tr>")
    parts.append("</tbody></table></div>")
    return "".join(parts), index


def render(text: str) -> str:
    """Рендерит Markdown в HTML (без внешних зависимостей)."""
    lines = text.replace("\r\n", "\n").split("\n")
    output: list[str] = []
    paragraph: list[str] = []
    list_type: str | None = None
    index = 0

    def flush_paragraph() -> None:
        if paragraph:
            joined = " ".join(part.strip() for part in paragraph)
            output.append(f"<p>{_inline(joined)}</p>")
            paragraph.clear()

    def close_list() -> None:
        nonlocal list_type
        if list_type is not None:
            output.append(f"</{list_type}>")
            list_type = None

    while index < len(lines):
        raw = lines[index]
        stripped = raw.strip()
        escaped = html.escape(stripped, quote=False)

        # Блок кода
        if stripped.startswith("```"):
            flush_paragraph()
            close_list()
            index += 1
            code: list[str] = []
            while index < len(lines) and not lines[index].strip().startswith("```"):
                code.append(lines[index])
                index += 1
            output.append(
                "<pre><code>" + html.escape("\n".join(code), quote=False) + "</code></pre>"
            )
            index += 1
            continue

        # Таблица
        if stripped.startswith("|") and index + 1 < len(lines) and _TABLE_SEPARATOR.match(
            lines[index + 1].strip()
        ):
            flush_paragraph()
            close_list()
            table_html, index = _table(lines, index)
            output.append(table_html)
            continue

        if not stripped:
            flush_paragraph()
            close_list()
            index += 1
            continue

        # Заголовки
        if stripped.startswith("#"):
            flush_paragraph()
            close_list()
            level = len(stripped) - len(stripped.lstrip("#"))
            level = min(max(level, 1), 6)
            title = stripped[level:].strip()
            output.append(
                f'<h{level} id="{anchor(title)}">{_inline(html.escape(title))}</h{level}>'
            )
            index += 1
            continue

        # Горизонтальная линия
        if stripped in {"---", "***", "___"}:
            flush_paragraph()
            close_list()
            output.append("<hr />")
            index += 1
            continue

        # Цитата
        if stripped.startswith(">"):
            flush_paragraph()
            close_list()
            output.append(f"<blockquote>{_inline(html.escape(stripped[1:].strip()))}</blockquote>")
            index += 1
            continue

        # Списки
        unordered = re.match(r"^[-*+]\s+(.*)$", stripped)
        ordered = re.match(r"^\d+[.)]\s+(.*)$", stripped)
        if unordered or ordered:
            flush_paragraph()
            wanted = "ul" if unordered else "ol"
            if list_type != wanted:
                close_list()
                output.append(f"<{wanted}>")
                list_type = wanted
            content = (unordered or ordered).group(1)  # type: ignore[union-attr]
            output.append(f"<li>{_inline(html.escape(content))}</li>")
            index += 1
            continue

        paragraph.append(escaped)
        index += 1

    flush_paragraph()
    close_list()
    return "\n".join(output)
