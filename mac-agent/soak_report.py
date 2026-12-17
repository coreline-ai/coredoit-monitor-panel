"""Read passive test data without publishing device or process identifiers."""
import csv
import json
import sys


def summarize(rows):
    if not rows:
        raise ValueError("empty capture")
    times = [int(row["elapsed_s"]) for row in rows]
    gaps = [b-a for a,b in zip(times,times[1:])]
    if times[0] != 0 or any(gap <= 0 for gap in gaps):
        raise ValueError("invalid sample timeline")
    def stats(field):
        values = [int(row[field]) for row in rows if row[field]]
        return {"samples":len(values), "min":min(values), "max":max(values),
                "first":values[0], "last":values[-1]} if values else {"samples":0}
    complete = (times[-1] >= 28800 and max(gaps, default=0) <= 65
                and len({r["agent_pid"] for r in rows}) == 1
                and all(r["agent_pid"] and r["tcp_established"] == "1"
                        and r["agent_rss_kib"] and r["tablet_pss_kib"] for r in rows))
    return {"eight_hour_samples_ok":complete, "elapsed":times[-1], "samples":len(rows), "max_gap":max(gaps, default=0),
            "processes":len({r["agent_pid"] for r in rows if r["agent_pid"]}),
            "offline":sum(r["tcp_established"]=="0" for r in rows),
            "unknown":sum(r["tcp_established"] not in ("1","0") for r in rows),
            **{k:stats(k) for k in ["agent_rss_kib","tablet_pss_kib","battery_pct","temp_tenths_c"]}}


if __name__=="__main__":
    with open(sys.argv[1],newline="") as src:
        print(json.dumps(summarize(list(csv.DictReader(src))),indent=2))
