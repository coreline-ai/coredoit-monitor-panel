"""Read aggregate counters only. stdout is a strict, small wire DTO."""
import concurrent.futures
import json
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


def capture():
    # Forward the original statusLine bytes unchanged, even on invalid input.
    raw = sys.stdin.buffer.read()
    try:
        data = claude(json.loads(raw))
        if data["windows"] or "contextTokens" in data:
            atomic(CACHE, json.dumps(data))
        else:
            CACHE.unlink(missing_ok=True)
    except Exception:
        pass
    if "--forward" in sys.argv:
        sys.stdout.buffer.write(raw)


def atomic(path, text):
    import tempfile
    path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(mode="w", dir=path.parent, delete=False) as out:
        out.write(text)
    os.replace(out.name, path)


def configure(undo):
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
        if cmd != wrapped(prefix, previous.get("command", "")):
            raise SystemExit("Status line changed; leaving it untouched")
        if previous:
            settings["statusLine"] = previous
        else:
            settings.pop("statusLine", None)
        CACHE.unlink(missing_ok=True)
    else:
        if not isinstance(cmd, str) or old.get("type","command") != "command":
            raise SystemExit("Unsupported status line")
        if cmd.startswith(prefix):
            if not backup.exists():
                raise SystemExit("Missing backup")
            atomic(here, Path(__file__).read_text())
            return
        if backup.exists() and json.loads(backup.read_text()).get("statusLine", {}) != old:
            raise SystemExit("Existing backup differs; refusing to overwrite")
        if not backup.exists():
            atomic(backup, original)
        atomic(here, Path(__file__).read_text())
        settings["statusLine"] = dict(old, type="command", command=wrapped(prefix,cmd))
    if config.exists() and config.read_text() != original:
        raise SystemExit("Settings changed")
    atomic(config, json.dumps(settings, ensure_ascii=False, indent=2) + "\n")


def wrapped(prefix, original):
    return prefix + (" --forward | (\n" + original + "\n)" if original else "")


def read_claude():
    if not CACHE.exists():
        return {"state":"waiting"}
    c = json.loads(CACHE.read_text())
    stamp = int(c["at"])
    if not 0 <= time.time()-stamp <= 900:
        return {"state":"old"}
    out = report([window(w.get("used"),w.get("minutes"),w.get("reset")) for w in c["windows"][:2]])
    tokens=c.get("contextTokens")
    if type(tokens) is int and 0<tokens<2**53:
        out["contextTokens"]=tokens
    out["at"] = stamp
    return out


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
                       stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, timeout=12,check=True)
    return r.stdout


def codex():
    init = dict(method="initialize",id=1,params=dict(clientInfo=dict(name="coredoit_panel",version="5.0.1")))
    query = dict(method="account/rateLimits/read",id=2,params={})
    payload = "".join(json.dumps(m)+"\n" for m in (init,dict(method="initialized"),query))
    for line in call("codex",["app-server","--listen","stdio://"],payload).splitlines():
        msg=json.loads(line)
        if msg.get("id")==2:
            limits=msg["result"]["rateLimits"]
            return report([window(v.get("usedPercent"),v.get("windowDurationMins"),v.get("resetsAt"))
                           for k in ("primary","secondary") for v in [limits.get(k)] if isinstance(v,dict)])
    return {"state":"error"}


def grok():
    try:
        plan = json.loads(call("grok",["usage","--json"]))
        w = window(plan.get("usedPercent"),plan.get("windowDurationMins"),plan.get("resetsAt"))
        if w:
            return report([w])
    except (ValueError,subprocess.SubprocessError,AttributeError):
        pass
    # A plan can be unavailable even for an authenticated CLI. Never infer
    # its limit from a single session. Retry transient failures once.
    try:
        return grok_session()
    except (subprocess.TimeoutExpired,subprocess.CalledProcessError,ValueError,KeyError):
        time.sleep(1)
        return grok_session()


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
    except subprocess.TimeoutExpired:
        return {"state":"timeout"}
    except FileNotFoundError:
        return {"state":"missing"}
    except Exception:
        return {"state":"error"}


if __name__=="__main__":
    if sys.argv[1:] and sys.argv[1]=="capture":
        capture()
    elif sys.argv[1:] in (["install"],["restore"]):
        configure(sys.argv[1]=="restore")
    else:
        with concurrent.futures.ThreadPoolExecutor(3) as pool:
            print(json.dumps(dict(zip(["claude","codex","grok"],pool.map(safe,[read_claude,codex,grok])))))
