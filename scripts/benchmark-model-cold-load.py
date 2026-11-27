"""Fresh-JVM CPU cold loads with an empty application cache; the OS file cache is retained.

Example: python scripts/benchmark-model-cold-load.py --java <java.exe> --classpath-file <cp.txt>
  --output build/cold-load-samples --repetitions 5 small.ysm medium.ysm large.ysm
Java stage logs include 2 ms heap/direct/budget samples. This runner independently samples RSS.
"""
import argparse
import ctypes
import json
import os
from pathlib import Path
import re
import subprocess
import threading
import time


def resident_reader(pid):
    if os.name == "nt":
        from ctypes import wintypes

        class Counters(ctypes.Structure):
            _fields_ = [("cb", wintypes.DWORD), ("faults", wintypes.DWORD)] + [
                (name, ctypes.c_size_t) for name in (
                    "peakWorkingSet", "workingSet", "peakPaged", "paged", "peakNonpaged", "nonpaged",
                    "pagefile", "peakPagefile")]

        kernel = ctypes.WinDLL("kernel32", use_last_error=True)
        psapi = ctypes.WinDLL("psapi", use_last_error=True)
        kernel.OpenProcess.argtypes = [wintypes.DWORD, wintypes.BOOL, wintypes.DWORD]
        kernel.OpenProcess.restype = wintypes.HANDLE
        kernel.CloseHandle.argtypes = [wintypes.HANDLE]
        psapi.GetProcessMemoryInfo.argtypes = [wintypes.HANDLE, ctypes.POINTER(Counters), wintypes.DWORD]
        handle = kernel.OpenProcess(0x0400 | 0x0010, False, pid)
        if not handle:
            raise ctypes.WinError(ctypes.get_last_error())

        def read():
            counters = Counters()
            counters.cb = ctypes.sizeof(counters)
            if not psapi.GetProcessMemoryInfo(handle, ctypes.byref(counters), counters.cb):
                return None
            return counters.workingSet, counters.peakWorkingSet

        return read, lambda: kernel.CloseHandle(handle)
    if Path("/proc").is_dir():
        def read():
            try:
                text = Path(f"/proc/{pid}/status").read_text()
                rss = re.search(r"VmRSS:\s+(\d+)", text)
                peak = re.search(r"VmHWM:\s+(\d+)", text)
                return (int(rss[1]) * 1024, int(peak[1]) * 1024) if rss and peak else None
            except FileNotFoundError:
                return None
        return read, lambda: None
    raise RuntimeError("RSS sampling currently supports Windows and Linux")


def run(args, source, route, repetition, classpath):
    label = f"{source.stem}-{route}-{repetition}"
    argfile = args.output / (label + ".args")
    native = route == "native-source"
    vmargs = ["-Xmx3g", "--enable-native-access=ALL-UNNAMED", "-Djava.awt.headless=true",
              "-XX:+EnableDynamicAgentLoading", "-Dysm.benchmark.coldOnly=true",
              f"-Dysm.benchmark.backend={'java' if route == 'java' else 'auto'}",
              f"-Dysm.native.minEncryptedSourceBytes={0 if native else 9223372036854775807}",
              "-cp", classpath, "com.elfmcys.yesstevemodel.performance.ModelBuildBenchmark", str(source), "--library"]
    argfile.write_text("\n".join('"' + arg.replace("\\", "/").replace('"', '\\"') + '"' for arg in vmargs), encoding="utf-8")
    process = subprocess.Popen([str(args.java), "@" + str(argfile)], cwd=args.root,
                               stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    read_rss, release = resident_reader(process.pid)
    done = threading.Event()
    loading = threading.Event()
    peaks = {"sampledProcessPeakRssBytes": 0, "processHighWaterRssBytes": 0, "sampledLoadPeakRssBytes": 0}

    def sample():
        while not done.is_set():
            memory = read_rss()
            if memory:
                peaks["sampledProcessPeakRssBytes"] = max(peaks["sampledProcessPeakRssBytes"], memory[0])
                peaks["processHighWaterRssBytes"] = max(peaks["processHighWaterRssBytes"], memory[1])
                if loading.is_set():
                    peaks["sampledLoadPeakRssBytes"] = max(peaks["sampledLoadPeakRssBytes"], memory[0])
            done.wait(0.002)

    sampler = threading.Thread(target=sample, daemon=True)
    sampler.start()
    lines = []
    try:
        with (args.output / (label + ".log")).open("wb") as log:
            for line in process.stdout:
                log.write(line)
                text = line.decode("utf-8", errors="replace")
                lines.append(text)
                if "[YSM Load Window] start" in text:
                    loading.set()
                if "[YSM Load Window] end" in text:
                    loading.clear()
        code = process.wait()
    finally:
        done.set()
        sampler.join()
        release()
    if code:
        raise RuntimeError(f"{label} failed ({code}); see {label}.log")
    text = "".join(lines)
    total = re.search(r"totalThroughBase=([\d.]+)ms", text)
    shape = re.search(r"Shape\[bones=(\d+), cubes=(\d+), faces=(\d+)\]", text)
    if not total or not shape:
        raise RuntimeError(f"Missing full CPU timing or shape in {label}.log")
    result = {"run": label, "source": str(source), "sourceBytes": source.stat().st_size,
              "route": route, "repetition": repetition, "totalCpuMs": float(total[1]),
              "shape": list(map(int, shape.groups())), "rssSampleIntervalMs": 2, **peaks}
    for key in ("initialHeap", "sampledPeakHeap", "sampledPeakDirect", "sampledPeakBudget", "allocatedBytes"):
        match = re.search(key + r"=(\d+)", text)
        if match:
            result[key] = int(match[1])
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java", required=True, type=Path)
    parser.add_argument("--classpath-file", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[1])
    parser.add_argument("--repetitions", type=int, default=5)
    parser.add_argument("--routes", nargs="+", choices=["java", "java-source", "native-source"],
                        default=["java", "java-source", "native-source"])
    parser.add_argument("sources", nargs="+", type=Path)
    args = parser.parse_args()
    if args.repetitions < 1:
        parser.error("repetitions must be positive")
    args.output = args.output.resolve()
    args.output.mkdir(parents=True, exist_ok=True)
    sources = [source.resolve(strict=True) for source in args.sources]
    if len({source.stem for source in sources}) != len(sources):
        parser.error("source filenames must have unique stems")
    classpath = args.classpath_file.read_text(encoding="utf-8-sig").strip()
    results = []
    for repetition in range(1, args.repetitions + 1):
        for source in sources:
            for route in args.routes if repetition % 2 else reversed(args.routes):
                result = run(args, source, route, repetition, classpath)
                results.append(result)
                print(json.dumps(result), flush=True)
                (args.output / "results.json").write_text(json.dumps(results, indent=2), encoding="utf-8")
    for source in sources:
        shapes = {tuple(row["shape"]) for row in results if row["source"] == str(source)}
        if len(shapes) != 1:
            raise RuntimeError(f"Geometry shape differs between routes: {source}")


if __name__ == "__main__":
    main()
