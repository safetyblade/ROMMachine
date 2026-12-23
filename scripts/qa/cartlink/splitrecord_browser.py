"""Exercise the exact offline SR-01 provider and save its messages for Android contract tests."""
import json
from pathlib import Path
from urllib.parse import urlsplit
from playwright.sync_api import sync_playwright

root = Path("lemuroid-app/src/main/assets/cartlink/splitrecord")
origin = "https://splitrecord.vercel.app"
nonce = "11111111-1111-4111-8111-111111111111"
allowed = {"cartlink-reference.html", "icon.svg", "summit.svg", "provider.js", "navigation.js",
           "reference.js", "reference.css", "sans.woff2", "mono.woff2"}
requests, errors = [], []


def serve(route):
    url = route.request.url
    path = urlsplit(url).path[1:]
    assert url.startswith(origin + "/") and path in allowed
    requests.append(path)
    route.fulfill(path=root / path)


with sync_playwright() as engine:
    browser = engine.chromium.launch(executable_path="/usr/bin/chromium")
    page = browser.new_page(viewport={"width": 360, "height": 640}, has_touch=True, service_workers="block")
    page.route("**/*", serve)
    page.on("pageerror", lambda error: errors.append(str(error)))
    page.set_default_timeout(5000)
    session = page.context.new_cdp_session(page)
    session.send("Performance.enable")

    def heap():
        session.send("HeapProfiler.collectGarbage")
        return session.send("Runtime.getHeapUsage")["usedSize"]

    def tasks():
        return next(m["value"] for m in session.send("Performance.getMetrics")["metrics"]
                    if m["name"] == "TaskDuration")

    baseline = heap()
    page.goto(origin + "/cartlink-reference.html?embed=1&cartlink=1#" + nonce)
    page.get_by_text("Run reference", exact=True).wait_for()
    page.evaluate("""nonce=>{
      window.messages=[];
      const channel=new MessageChannel();
      window.send=fields=>channel.port1.postMessage(JSON.stringify({v:2,nonce,...fields}));
      channel.port1.onmessage=e=>{
        if(e.data==='ready/2/'+nonce)return send({type:'search-init'});
        const msg=JSON.parse(e.data);
        if(msg.type==='context-request')return send({type:'context-response',topic:'game',requestId:1,data:{editionId:'sm64'}});
        messages.push(msg);
      };
      window.postMessage('cartlink/1/'+nonce,location.origin,[channel.port2]);
    }""", nonce)
    page.wait_for_function("document.querySelector('select').value==='sm64'")
    ready = page.evaluate("performance.now()")
    used = heap() - baseline
    start = tasks()
    page.wait_for_timeout(1000)
    idle = tasks() - start
    print(f"SplitRecord Chromium · context {ready:.1f} ms, heap delta {used} B, idle {idle*1000:.2f} ms/s")
    page.keyboard.press("ArrowDown")
    assert page.evaluate("document.activeElement.type") == "search"
    page.keyboard.press("ArrowDown")
    assert page.evaluate("document.activeElement.tagName") == "BUTTON"
    page.get_by_label("Game context").select_option("kirby")
    page.get_by_label("Search reference").fill("zzzdummy")
    page.get_by_text("No matches.", exact=False).wait_for()
    page.get_by_label("Game context").select_option("")
    page.set_viewport_size({"width": 640, "height": 320})
    page.evaluate("send({type:'search',kind:'routes',query:'120 star',offset:0,requestId:7})")
    page.wait_for_function("messages.at(-1).type==='search-results'")
    assert page.evaluate("messages.at(-1).results[0].id") == "sm64-route"
    page.evaluate("send({type:'open-record',kind:'routes',id:'sm64-route'})")
    page.get_by_text("Pin 1–16", exact=True).first.tap()
    page.wait_for_function("messages.at(-1).type==='reference'")
    assert page.evaluate("messages.at(-1).interactive.entries.length") == 16
    page.get_by_text("Pin 17–18", exact=True).first.tap()
    page.wait_for_function("messages.filter(m=>m.type==='reference').length===2")
    assert page.evaluate("messages.at(-1).interactive.entries.length") == 2
    assert not errors, errors
    assert page.evaluate("document.documentElement.scrollWidth<=innerWidth")
    data = page.evaluate("messages")
    browser.close()
print("SplitRecord offline bridge passed", len(requests), "local requests,", len(data), "messages")
Path("lemuroid-app/src/test/resources/cartlink/splitrecord.json").write_text(
    json.dumps(data, ensure_ascii=False, indent=2) + "\n")
