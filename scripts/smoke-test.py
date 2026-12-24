"""Smoke test a running LinkKar stack without third-party Python packages."""
import json, os, time, urllib.request, urllib.error, uuid
BASE = os.environ.get("LINKKAR_BASE", "http://localhost:8080").rstrip("/")
class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None
CLIENT = urllib.request.build_opener(NoRedirect)
def request(method, path, payload=None, token=None, expected=200):
    headers={"Accept":"application/json"}
    if payload is not None: headers["Content-Type"]="application/json"
    if token: headers["Authorization"]="Bearer "+token
    req=urllib.request.Request(BASE+path, data=json.dumps(payload).encode() if payload is not None else None, headers=headers, method=method)
    try: response=CLIENT.open(req, timeout=10)
    except urllib.error.HTTPError as error: response=error
    with response:
        content=response.read()
        assert response.code==expected,(path,response.code,content[:300])
        return (json.loads(content) if content and response.headers.get("Content-Type","").startswith("application/json") else None,response.headers)
for attempt in range(60):
    try:
        request("GET","/actuator/health")
        break
    except (OSError,AssertionError):
        if attempt==59: raise
        time.sleep(2)
suffix=uuid.uuid4().hex[:12]
auth,_=request("POST","/api/v1/auth/register",{"name":"CI Smoke","email":suffix+"@example.test","password":"CI-only-secret-12345"},expected=201)
token=auth["token"]
link,_=request("POST","/api/v1/urls",{"originalUrl":"https://example.com/","customAlias":suffix},token,201)
assert link["code"]==suffix
_,headers=request("GET","/r/"+suffix,expected=302)
assert headers["Location"]=="https://example.com/"
analytics,_=request("GET",f"/api/v1/urls/{link['id']}/analytics",token=token)
assert analytics["totalClicks"]==1
request("DELETE",f"/api/v1/urls/{link['id']}",token=token,expected=204)
request("GET","/r/"+suffix,expected=410)
print("PASS: registration, link creation, redirect, analytics, disabling")
