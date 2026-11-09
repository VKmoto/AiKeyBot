"""Метрики RED без внешних зависимостей.

Считаем счётчики и гистограмму в памяти процесса, отдаём в формате Prometheus.
p50/p95/p99 считаются на стороне Prometheus через histogram_quantile по бакетам.
"""
from __future__ import annotations

import threading

BUCKETS = (0.005, 0.01, 0.025, 0.05, 0.1, 0.25, 0.5, 1.0, 2.5, 5.0, 10.0, 30.0)

_lock = threading.Lock()
_counts: dict[tuple[str, str, str], int] = {}
_hist: dict[tuple[str, str], dict] = {}


def record_request(method: str, path: str, status: int, duration: float) -> None:
    key = (method, path, str(status))
    with _lock:
        _counts[key] = _counts.get(key, 0) + 1
        hist = _hist.setdefault(
            (method, path),
            {"buckets": [0] * len(BUCKETS), "sum": 0.0, "count": 0},
        )
        hist["sum"] += duration
        hist["count"] += 1
        for index, edge in enumerate(BUCKETS):
            if duration <= edge:
                hist["buckets"][index] += 1


def _escape(value: str) -> str:
    return value.replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n")


def render_metrics(extra_lines: list[str] | None = None) -> str:
    lines: list[str] = [
        "# HELP aikeybot_http_requests_total HTTP requests",
        "# TYPE aikeybot_http_requests_total counter",
    ]
    with _lock:
        counts = dict(_counts)
        hist = {key: dict(value, buckets=list(value["buckets"])) for key, value in _hist.items()}

    for (method, path, status), value in sorted(counts.items()):
        lines.append(
            f'aikeybot_http_requests_total{{method="{_escape(method)}",'
            f'path="{_escape(path)}",status="{_escape(status)}"}} {value}'
        )

    lines += [
        "# HELP aikeybot_http_request_duration_seconds HTTP request duration",
        "# TYPE aikeybot_http_request_duration_seconds histogram",
    ]
    for (method, path), data in sorted(hist.items()):
        cumulative = 0
        for edge, bucket in zip(BUCKETS, data["buckets"]):
            cumulative += bucket
            lines.append(
                f'aikeybot_http_request_duration_seconds_bucket{{method="{_escape(method)}",'
                f'path="{_escape(path)}",le="{edge}"}} {cumulative}'
            )
        lines.append(
            f'aikeybot_http_request_duration_seconds_bucket{{method="{_escape(method)}",'
            f'path="{_escape(path)}",le="+Inf"}} {data["count"]}'
        )
        lines.append(
            f'aikeybot_http_request_duration_seconds_sum{{method="{_escape(method)}",'
            f'path="{_escape(path)}"}} {data["sum"]:.6f}'
        )
        lines.append(
            f'aikeybot_http_request_duration_seconds_count{{method="{_escape(method)}",'
            f'path="{_escape(path)}"}} {data["count"]}'
        )
    if extra_lines:
        lines.extend(extra_lines)
    return "\n".join(lines) + "\n"


def reset_metrics() -> None:
    with _lock:
        _counts.clear()
        _hist.clear()
