#!/usr/bin/env python3
"""DB 없이 디스크만 계속 써서, 쓴 양이 쌓이면 느려지는지 잰다. 약 4분 걸린다.

사용법: python3 loadtest/disk-check.py > disk.md
부하 테스트에서 초당 800건일 때와 비슷하게, 1GB 파일의 여러 곳에 초당 약 70MB를 쓰며 매번 디스크에 저장한다.
모두 약 16GB를 쓴다. 다른 측정과 동시에 돌리지 않는다. 임시 파일은 현재 폴더에 만들고 끝나면 지운다.
"""
import glob
import os
import random
import sys
import tempfile
import time

MB = 1024 * 1024
FILE_SIZE = 1024 * MB
BLOCK = 72 * 1024
RATE = 70 * MB
TOTAL = int(os.environ.get("TOTAL_MB", 16 * 1024)) * MB
STEP = 15


def read(path):
    try:
        with open(path) as file:
            return file.read().strip()
    except OSError:
        return None


def ssd_temperature():
    """NVMe가 여러 개면 가장 높은 온도. 읽을 수 없으면 빈칸."""
    paths = glob.glob("/sys/class/nvme/nvme*/hwmon*/temp1_input") \
        + glob.glob("/sys/class/nvme/nvme*/device/hwmon/hwmon*/temp1_input")
    values = [int(value) for value in map(read, paths) if value]
    return f"{max(values) / 1000:.0f}" if values else ""


def main():
    models = {read(path) for path in glob.glob("/sys/block/*/device/model")} - {None}
    print(f"디스크: {', '.join(sorted(models)) or '알 수 없음'}\n")
    print("| 지난 시간(초) | 쓴 양 GB | 쓰기 MB/초 | 저장 1번 중앙값 ms | 저장 1번 p95 ms | SSD 온도 |")
    print("| ---: | ---: | ---: | ---: | ---: | ---: |", flush=True)
    data = os.urandom(BLOCK)
    with tempfile.NamedTemporaryFile(prefix="disk-check-", dir=".") as file:
        fd = file.fileno()
        chunk = os.urandom(MB)
        for _ in range(FILE_SIZE // MB):
            file.write(chunk)
        file.flush()
        os.fsync(fd)

        written, reported, times = 0, 0, []
        begin = step_begin = time.monotonic()
        while written < TOTAL:
            offset = random.randrange((FILE_SIZE - BLOCK) // 4096) * 4096
            started = time.monotonic()
            os.pwrite(fd, data, offset)
            os.fdatasync(fd)
            now = time.monotonic()
            times.append((now - started) * 1000)
            written += BLOCK
            if now - step_begin >= STEP or written >= TOTAL:
                times.sort()
                print(f"| {now - begin:.0f} | {(FILE_SIZE + written) / MB / 1024:.1f} "
                      f"| {(written - reported) / MB / (now - step_begin):.1f} "
                      f"| {times[len(times) // 2]:.2f} | {times[int(len(times) * 0.95)]:.2f} "
                      f"| {ssd_temperature()} |", flush=True)
                step_begin, reported, times = now, written, []
            ahead = begin + written / RATE - now
            if ahead > 0:
                time.sleep(ahead)


if __name__ == "__main__":
    if len(sys.argv) != 1:
        sys.exit(__doc__)
    main()
