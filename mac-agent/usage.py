"""Read aggregate counters only. stdout is a strict, small wire DTO."""
import concurrent.futures
import json
import fcntl
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
import time

HOME = Path.home()
ROOT = HOME / ".coredoit-panel"
CACHE = ROOT / "claude.json"
PY = "/usr/bin/python3"


def window(used, minutes, reset):
    if type(used) not in (float, int) or not 0 <= used <= 100:
        return None
    if type(minutes) is not int or not 1 <= minutes <= 525600:
        return None
    if reset is not None and (type(reset) not in (float,int) or not 0 < reset < 4102444800):
        return None
    w = dict(used=round(used, 2), minutes=minutes)
    if type(reset) in (float, int) and 0 < reset < 4102444800:
        w["reset"] = int(reset)
    return w


def report(windows):
    return dict(at=int(time.time()), windows=[w for w in windows if w])


def claude(payload):
    rates = payload.get("rate_limits") or {}
    result = report([window(v.get("used_percentage"), minutes, v.get("resets_at"))
                   for key, minutes in (("five_hour", 300), ("seven_day", 10080))
                   for v in [rates.get(key)] if isinstance(v, dict)])


    context=payload.get("context_window") or {}
    if isinstance(context,dict):
        counts=[context.get(k) for k in ("total_input_tokens","total_output_tokens")]
        if all(type(n) is int and 0<=n<2**52 for n in counts) and sum(counts)>0:
            result["contextTokens"]=sum(counts)
    return result


def fresh_windows(data, now):
    for item in data.get("windows", []):
        stamp = item.get("at", data["at"])
        w = window(item.get("used"), item.get("minutes"), item.get("reset"))
        if (w and w["minutes"] in (300, 10080) and 0 <= now-stamp <= 900
                and w.get("reset", now+1) > now):
            yield dict(w, at=stamp)


def remember(payload):
    data = claude(payload)
    now = data["at"]
    sid = payload.get("session_id")
    scope = [os.environ.get("CLAUDE_CONFIG_DIR", ""), sid]
    key = hashlib.sha256(json.dumps(scope).encode()).hexdigest() if isinstance(sid, str) and sid else None
    ROOT.mkdir(mode=0o700, parents=True, exist_ok=True)
    with (ROOT / "usage.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        try:
            cache = json.loads(CACHE.read_text())
        except (FileNotFoundError, ValueError):
            cache = {}
        sessions = cache.get("sessions", {})
        previous = sessions.get(key, {}) if key else {}
        merged = {w["minutes"]: w for w in fresh_windows(previous, now)}
        for item in data["windows"]:
            merged[item["minutes"]] = dict(item, at=now)
        data["windows"] = list(merged.values())
        if key:
            sessions[key] = data
        recent = sorted(((k, v) for k, v in sessions.items() if 0 <= now-v["at"] <= 900),
                        key=lambda pair: pair[1]["at"], reverse=True)[:16]
        atomic(CACHE, json.dumps(dict(data, sessions=dict(recent))))


def capture():
    # Forward the original statusLine bytes unchanged, even on invalid input.
    raw = sys.stdin.buffer.read()
    try:
        remember(json.loads(raw))
    except Exception:
        pass
    if "--forward" in sys.argv:
        sys.stdout.buffer.write(raw)
    else:
        try:
            data = read_claude()
            fields = [("5h" if w["minutes"] == 300 else "7d") + " " + str(w["used"]) + "%"
                      for w in data.get("windows", [])]
            if not fields and "contextTokens" in data:
                fields.append(str(data["contextTokens"]) + " tokens")
            print("Coredoit · " + (" · ".join(fields) or "waiting"))
        except Exception:
            pass


def atomic(path, text):
    import tempfile
    path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(mode="w", dir=path.parent, delete=False) as out:
        out.write(text)
    os.replace(out.name, path)


def configure(undo, standalone=False):
    config = HOME / ".claude/settings.json"
    original = config.read_text() if config.exists() else "{}"
    settings = json.loads(original)
    backup = ROOT / "settings.before-ai.json"
    here = ROOT / "usage.py"
    prefix = PY + ' -I "$HOME/.coredoit-panel/usage.py" capture'
    old = settings.get("statusLine", {})
    cmd = old.get("command", "")
    if undo:
        previous = json.loads(backup.read_text()).get("statusLine", {})
        if cmd not in (prefix, wrapped(prefix, previous.get("command", ""))):
            raise SystemExit("Status line changed; leaving it untouched")
        if previous:
            settings["statusLine"] = previous
        else:
            settings.pop("statusLine", None)
    else:
        if not isinstance(cmd, str) or old.get("type","command") != "command":
            raise SystemExit("Unsupported status line")
        if backup.exists():
            previous = json.loads(backup.read_text()).get("statusLine", {})
            if cmd in (prefix, wrapped(prefix, previous.get("command", ""))):
                cmd = previous.get("command", "")
            elif previous != old:
                raise SystemExit("Status line changed; leaving it untouched")
        elif cmd.startswith(prefix):
            raise SystemExit("Missing backup")
        else:
            atomic(backup, original)
        atomic(here, Path(__file__).read_text())
        target = prefix if standalone else wrapped(prefix, cmd)
        if target == old.get("command"):
            return
        settings["statusLine"] = dict(old, type="command", command=target)
    if (config.read_text() if config.exists() else "{}") != original:
        raise SystemExit("Settings changed")
    atomic(config, json.dumps(settings, ensure_ascii=False, indent=2) + "\n")
    if undo:
        CACHE.unlink(missing_ok=True)


def wrapped(prefix, original):
    return prefix + (" --forward | (\n" + original + "\n)" if original else "")


def hook_ready():
    try:
        command = json.loads((HOME / ".claude/settings.json").read_text())["statusLine"]["command"]
        return command.startswith(PY + ' -I "$HOME/.coredoit-panel/usage.py" capture') and (ROOT / "usage.py").is_file()
    except (OSError, ValueError, KeyError, TypeError, AttributeError):
        return False


def read_claude():
    if not CACHE.exists():
        return {"state":"waiting" if hook_ready() else "hook"}
    c = json.loads(CACHE.read_text())
    stamp = int(c["at"])
    if not 0 <= time.time()-stamp <= 900:
        return {"state":"old"}
    out = report(list(fresh_windows(c, int(time.time()))))
    tokens=c.get("contextTokens")
    if type(tokens) is int and 0<tokens<2**53:
        out["contextTokens"]=tokens
    if not out["windows"] and "contextTokens" not in out:
        return {"state":"unsupported"}
    out["at"] = stamp
    return out


def failure(message):
    text = message.lower()
    if "can't show your plan's usage" in text:
        return "unsupported"
    if any(term in text for term in ("not logged in", "not signed in", "unauthorized", "login required", "authentication required")):
        return "auth"
    return "error"


def call(name, args, payload=""):
    import shutil
    paths = [HOME/".local/bin", HOME/".grok/bin", "/opt/homebrew/bin", "/usr/local/bin"]
    paths += [p/"bin" for p in sorted((HOME/".local/cbot-tools").glob("node-v*"),reverse=True)]
    path = ":".join(map(str, paths)) + ":/usr/bin:/bin"
    exe = shutil.which(name, path=path)
    if not exe:
        raise FileNotFoundError(name)
    env = dict(os.environ, PATH=path)
    if name=="codex":
        from threading import Timer
        with subprocess.Popen([exe]+args,cwd=HOME,env=env,text=True,stdin=subprocess.PIPE,
                              stdout=subprocess.PIPE,stderr=subprocess.DEVNULL) as child:
            deadline=Timer(15,child.kill)
            deadline.start()
            try:
                lines=payload.splitlines()
                print(lines[0],file=child.stdin,flush=True)
                for line in child.stdout:
                    msg=json.loads(line)
                    if msg.get("id")==1:
                        print(*lines[1:],sep="\n",file=child.stdin,flush=True)
                    elif msg.get("id")==2:
                        return line
                raise TimeoutError
            finally:
                deadline.cancel()
                child.kill()
    r = subprocess.run([exe]+args, cwd=HOME, env=env, input=payload, text=True,
                       stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=12)
    if r.returncode:
        raise subprocess.CalledProcessError(r.returncode, args, stderr=r.stderr or r.stdout)
    return r.stdout


def codex():
    init = dict(method="initialize",id=1,params=dict(clientInfo=dict(name="coredoit_panel",version="5.2.0")))
    query = dict(method="account/rateLimits/read",id=2,params={})
    payload = "".join(json.dumps(m)+"\n" for m in (init,dict(method="initialized"),query))
    for line in call("codex",["app-server","--listen","stdio://"],payload).splitlines():
        msg=json.loads(line)
        if msg.get("id")==2:
            if "error" in msg:
                return {"state":failure(str(msg["error"]))}
            return codex_report(msg["result"])
    return {"state":"error"}


def codex_report(result):
    buckets = result.get("rateLimitsByLimitId") or {}
    main = buckets.get("codex") or result.get("rateLimits") or {}
    output = report([])
    plan = main.get("planType")
    if plan in ("free", "go", "plus", "pro", "team", "business", "enterprise", "edu"):
        output["plan"] = plan
    credits = main.get("credits") or {}
    balance = credits.get("balance")
    if credits.get("unlimited") is True:
        output["credit"] = "unlimited"
    elif credits.get("hasCredits") is False:
        output["credit"] = "none"
    elif re.fullmatch(r"[0-9]{1,12}(?:[.][0-9]{1,8})?", str(balance)):
        output["credit"] = str(balance)
    elif credits.get("hasCredits") is True:
        output["credit"] = "available"
    # Never relay server-provided bucket labels, account ids or upsell text.
    for group, limits in (("", main), ("spark",
                                        buckets.get("codex_spark") or buckets.get("spark"))):
        if not isinstance(limits, dict):
            continue
        for key in ("primary", "secondary"):
            value = limits.get(key)
            if isinstance(value, dict):
                w = window(value.get("usedPercent"), value.get("windowDurationMins"), value.get("resetsAt"))
                if w:
                    output["windows"].append(dict(w, group=group) if group else w)
    return output


def grok():
    reason = "format"
    try:
        plan = json.loads(call("grok",["usage","--json"]))
        w = window(plan.get("usedPercent"),plan.get("windowDurationMins"),plan.get("resetsAt"))
        if w:
            return report([w])
    except subprocess.CalledProcessError as err:
        reason = failure(err.stderr or "")
        if reason == "auth":
            return {"state":"auth"}
    except subprocess.TimeoutExpired:
        reason = "timeout"
    except (ValueError, AttributeError):
        pass
    # A plan can be unavailable even for an authenticated CLI. Never infer
    # its limit from a single session. Retry transient failures once.
    try:
        result = grok_session()
    except (subprocess.TimeoutExpired,subprocess.CalledProcessError,ValueError,KeyError):
        time.sleep(1)
        result = grok_session()
    return dict(result, planState=reason)


def grok_session():
    sessions=call("grok",["sessions","list","--all","--limit","1"])
    match=re.search(r"\b[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}\b",sessions)
    if not match:
        return {"state":"waiting"}
    row=json.loads(call("grok",["usage",match[0]]))["session"]
    total=row["totalTokens"]
    if type(total) is int and 0 <= total < 2**53:
        return dict(at=int(time.time()),tokens=total)
    return {"state":"error"}


def safe(fn):
    try:
        return fn()
    except (subprocess.TimeoutExpired, TimeoutError):
        return {"state":"timeout"}
    except subprocess.CalledProcessError as err:
        return {"state":failure(err.stderr or "")}
    except FileNotFoundError:
        return {"state":"missing"}
    except Exception:
        return {"state":"error"}


if __name__=="__main__":
    if sys.argv[1:] and sys.argv[1]=="capture":
        capture()
    elif sys.argv[1:] in (["install"],["restore"],["standalone"]):
        configure(sys.argv[1]=="restore", sys.argv[1]=="standalone")
    else:
        with concurrent.futures.ThreadPoolExecutor(3) as pool:
            print(json.dumps(dict(zip(["claude","codex","grok"],pool.map(safe,[read_claude,codex,grok])))))
