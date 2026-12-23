#!/usr/bin/env python3
"""지난 부하 테스트의 측정값을 Prometheus에서 꺼내 표로 만든다. 부하 테스트 환경이 켜져 있어야 한다.

사용법: python3 loadtest/metrics.py "2026-12-24 04:38" "2026-12-24 05:00" > metrics.md
시각은 한국 시간이다. 이미 지난 측정도 `down -v`로 지우기 전이면 꺼낼 수 있다.
"""
import json
import subprocess
import sys
from datetime import datetime, timedelta, timezone
from urllib.parse import urlencode

KST = timezone(timedelta(hours=9))
STEP = 15
MB = 1024 * 1024
TRANSFER = 'http_server_requests_seconds_count{uri="/api/v1/transfers",status="201"}'
DISK = 'device!~"loop.*|ram.*|dm-.*|md.*"'
STATUS = "mysql_global_status_innodb"

# (제목, 식, 나눌 값)
METRICS = [
    ("송금/초", f"sum(rate({TRANSFER}[30s]))", 1),
    ("연결 최대", "hikaricp_connections_max", 1),
    ("연결 사용", "hikaricp_connections_active", 1),
    ("연결 대기", "hikaricp_connections_pending", 1),
    ("CPU %", '100 * (1 - avg(rate(node_cpu_seconds_total{mode="idle"}[30s])))', 1),
    ("디스크 사용 %", f"100 * max(rate(node_disk_io_time_seconds_total{{{DISK}}}[30s]))", 1),
    ("디스크 쓰기 MB/초", f"max(rate(node_disk_written_bytes_total{{{DISK}}}[30s]))", MB),
    ("쓰기 1번 ms", f"1000 * sum(rate(node_disk_write_time_seconds_total{{{DISK}}}[30s]))"
                  f" / sum(rate(node_disk_writes_completed_total{{{DISK}}}[30s]))", 1),
    ("fsync/초", f"rate({STATUS}_data_fsyncs[30s])", 1),
    ("디스크에서 읽은 페이지/초", f"rate({STATUS}_buffer_pool_reads[30s])", 1),
    ("빈 페이지 대기/초", f"rate({STATUS}_buffer_pool_wait_free[30s])", 1),
    ("바뀐 페이지 MB", f"{STATUS}_buffer_pool_bytes_dirty", MB),
    ("redo 쓰기 MB/초", f"rate({STATUS}_os_log_written[30s])", MB),
    ("redo 쌓인 양 MB", f"{STATUS}_redo_log_current_lsn - {STATUS}_redo_log_checkpoint_lsn", MB),
    ("행 잠금 대기/초", f"rate({STATUS}_row_lock_waits[30s])", 1),
    ("최고 온도", "max(node_hwmon_temp_celsius)", 1),
    ("SSD 온도", "max(node_hwmon_temp_celsius * on(chip) group_left()"
                ' node_hwmon_chip_names{chip_name="nvme"})', 1),
]


def query(expression, start, end):
    url = "http://localhost:9090/api/v1/query_range?" + urlencode(
        {"query": expression, "start": start, "end": end, "step": STEP})
    result = subprocess.run(
        ["docker", "compose", "-p", "hanchi-loadtest", "exec", "-T", "prometheus", "wget", "-qO-", url],
        capture_output=True, text=True)
    if result.returncode != 0:
        sys.exit(f"Prometheus에서 읽지 못했습니다: {result.stderr.strip()}")
    series = json.loads(result.stdout)["data"]["result"]
    return {int(float(time)): float(value) for time, value in series[0]["values"]} if series else {}


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    start, end = (int(datetime.strptime(arg, "%Y-%m-%d %H:%M").replace(tzinfo=KST).timestamp())
                  for arg in sys.argv[1:])
    columns = [(title, query(expression, start, end), divisor) for title, expression, divisor in METRICS]
    print("| 시각 | " + " | ".join(title for title, _, _ in columns) + " |")
    print("| --- |" + " ---: |" * len(columns))
    for time in range(start, end + 1, STEP):
        cells = []
        for _, values, divisor in columns:
            value = values.get(time)
            cells.append("" if value is None or value != value else f"{value / divisor:.1f}")
        if any(cells):
            print(f"| {datetime.fromtimestamp(time, KST):%H:%M:%S} | " + " | ".join(cells) + " |")


if __name__ == "__main__":
    main()
