import tempfile, os, json, subprocess, sys, runpy
from pathlib import Path

script=Path(__file__).resolve().parents[1]/"usage.py"
with tempfile.TemporaryDirectory() as tmp:
    os.environ["HOME"]=tmp
    settings=Path(tmp)/".claude/settings.json"
    settings.parent.mkdir()
    original={"statusLine":{"type":"command","command":"cat","padding":1},"untouched":True}
    settings.write_text(json.dumps(original))
    def execute(*args):
        subprocess.check_call([sys.executable,"-I",script,*args])
    execute("install")
    execute("install")
    cmd=json.loads(settings.read_text())["statusLine"]["command"]
    raw=b'{"private":"not sent","rate_limits":{"five_hour":{"used_percentage":0},"seven_day":{"used_percentage":100}}}\n'
    assert subprocess.check_output(["/bin/sh","-c",cmd],input=raw)==raw
    u=runpy.run_path(str(script))
    assert [w["used"] for w in u["read_claude"]()["windows"]]==[0,100]
    assert "private" not in u["CACHE"].read_text()
    for value in (-1,101,True,None,float("nan")):
        assert not u["window"](value,300,None)
    context=b'{"context_window":{"total_input_tokens":42,"total_output_tokens":8},"private":"secret"}'
    assert subprocess.check_output(["/bin/sh","-c",cmd],input=context)==context
    value=u["read_claude"]()
    assert value["contextTokens"]==50 and value["windows"]==[] and "secret" not in u["CACHE"].read_text()
    assert "contextTokens" not in u["claude"]({"context_window":{"total_input_tokens":True,"total_output_tokens":1}})
    assert u["window"](0,300,-1) is None
    execute("restore")
    assert json.loads(settings.read_text())==original and not u["CACHE"].exists()
    print("status line forwarding, backup, restore, filtering and boundaries OK")

    for failure, expected in [(FileNotFoundError(), "missing"),(subprocess.TimeoutExpired("cli",1), "timeout")]:
        def fail():
            raise failure
        assert u["safe"](fail)=={"state":expected}
    u["atomic"](u["CACHE"],json.dumps({"at":1,"windows":[]}))
    assert u["read_claude"]()=={"state":"old"}
    print("missing CLI, timeout and stale usage OK")

    calls=[]
    def cli(name,args):
        calls.append(args)
        if args==["usage","--json"]:
            raise subprocess.CalledProcessError(1,args)
        if args[0]=="sessions":
            return "12345678-1111-2222-3333-1234567890ab"
        if len(calls)==3:
            raise subprocess.TimeoutExpired("grok",1)
        return '{"session":{"totalTokens":123,"title":"private"}}'
    u["grok"].__globals__["call"]=cli
    result=u["grok"]()
    assert result["tokens"]==123 and len(calls)==5 and result["planState"]=="error" and "title" not in result
    u["grok"].__globals__["call"]=lambda *_:'{"usedPercent":70,"windowDurationMins":300}'
    assert u["grok"]()["windows"][0]["used"]==70
    print("Claude context, Grok retry, plan separation OK")
    assert u["failure"]("can't show your plan's usage here yet")=="unsupported"
    assert u["failure"]("Unauthorized: private")=="auth"
    assert u["failure"]("network unavailable")=="error"
    def send(sid, **rates):
        u["remember"]({"session_id":sid,"rate_limits":rates})
        return u["read_claude"]().get("windows",[])
    send("privateA", five_hour={"used_percentage":22})
    assert len(send("privateA", seven_day={"used_percentage":23}))==2
    assert not send("privateB") and len(send("privateA"))==2
    assert "privateA" not in u["CACHE"].read_text() and "sessions" not in u["read_claude"]()
    assert not list(u["fresh_windows"]({"at":100,"windows":[{"minutes":300,"used":1}]},1001))
    assert len(send("privateA",five_hour={"used_percentage":30,"resets_at":1}))==1
    u["CACHE"].unlink()
    assert u["read_claude"]()=={"state":"hook"}
    execute("install")
    assert u["read_claude"]()=={"state":"waiting"}
    u["remember"]({})
    assert u["read_claude"]()=={"state":"unsupported"}
    def denied(*args):
        raise subprocess.CalledProcessError(1, [], stderr="login required")
    u["grok"].__globals__["call"]=denied
    assert u["grok"]()=={"state":"auth"}
    limit={"primary":{"usedPercent":32,"windowDurationMins":300},"limitName":"private"}
    result=u["codex_report"]({"rateLimits":dict(limit,planType="plus",credits={"balance":"12.3"}),
        "accountId":"private","rateLimitsByLimitId":{"spark":limit,"private":limit}})
    assert result["plan"]=="plus" and result["credit"]=="12.3"
    assert len(result["windows"])==2 and result["windows"][1]["group"]=="spark"
    assert "private" not in json.dumps(result)
    execute("standalone")
    solo=json.loads(settings.read_text())["statusLine"]["command"]
    assert "--forward" not in solo and "cat" not in solo
    assert b"5h 0%" in subprocess.check_output(["/bin/sh","-c",solo],input=raw)
    execute("install")
    assert json.loads(settings.read_text())["statusLine"]["command"]==cmd
    execute("standalone")
    execute("restore")
    assert json.loads(settings.read_text())==original

with tempfile.TemporaryDirectory() as clean:
    os.environ["HOME"]=clean
    execute("standalone")
    config=Path(clean)/".claude/settings.json"
    command=json.loads(config.read_text())["statusLine"]["command"]
    assert command=='/usr/bin/python3 -I "$HOME/.coredoit-panel/usage.py" capture'
    assert subprocess.check_output(["/bin/sh","-c",command],input=context).strip().endswith(b"50 tokens")
    assert subprocess.check_output(["/bin/sh","-c",command],input=raw).strip().endswith(b"7d 100%")
    execute("restore")
    assert "statusLine" not in json.loads(config.read_text())
    print("Independent collector in clean home passed")
