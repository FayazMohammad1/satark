"""Generate small JSON HTTP clients for Satark's OpenAPI operation subset."""
import argparse
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent
CHECK = argparse.ArgumentParser()
CHECK.add_argument("--check", action="store_true")
checking = CHECK.parse_args().check


def emit(path, body):
    dest = ROOT / "generated" / path
    if checking:
        if not dest.exists() or dest.read_text() != body:
            raise SystemExit(f"Stale generated client: {dest}")
    else:
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text(body)


def ts_type(schema):
    if "$ref" in schema:
        return schema["$ref"].split("/")[-1]
    if "enum" in schema:
        return " | ".join(map(json.dumps, schema["enum"]))
    if schema["type"] == "array":
        return f"Array<{ts_type(schema['items'])}>"
    if schema["type"] == "object":
        fields = schema.get("properties", {})
        return "{ " + "; ".join(f"{k}: {ts_type(v)}" for k, v in fields.items()) + " }" if fields else "Record<string, unknown>"
    return {"string": "string", "integer": "number", "boolean": "boolean"}[schema["type"]]


for spec in ("public", "internal"):
    api = json.loads((ROOT / f"{spec}.json").read_text())
    cname = spec.title() + "Api"
    ts = [f"export type {k} = {ts_type(v)};" for k, v in api["components"]["schemas"].items()]
    java = ["package satark.client;", "import org.springframework.web.client.RestClient;",
            "import tools.jackson.databind.JsonNode;", f"public record {cname}(RestClient http) {{"]
    py = ["import httpx", "", f"class {cname}:", "    def __init__(self, http: httpx.Client):", "        self.http = http"]
    dart = ["import 'dart:convert';", "import 'package:http/http.dart' as http;", f"class {cname} {{",
            "  final String base;", "  final http.Client client;", f"  {cname}(this.base, this.client);"]
    for path, methods in api["paths"].items():
        for method, op in methods.items():
            name = op["operationId"]
            content = op["responses"]["200"]["content"]
            stream = "text/event-stream" in content
            has_id = "{id}" in path
            req = op.get("requestBody")
            body = ts_type(req["content"]["application/json"]["schema"]) if req else None
            res = ts_type(next(iter(content.values()))["schema"])
            args = (["id: string"] if has_id else []) + ([f"body: {body}"] if body else [])
            secured = any("telegramSecret" in rule for rule in op.get("security", []))
            if secured:
                args.append("secret: string")
            tpath = "`" + path.replace("{id}", "${encodeURIComponent(id)}") + "`"
            ts.append(f"export function {name}({', '.join(args)}) {{")
            if stream:
                ts.append(f"  return new EventSource({tpath});")
            else:
                opts = "{ method: '"+method.upper()+"'"+(', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body)' if body else '')+" }"
                if secured:
                    opts = opts.replace('"Content-Type":', '"X-Telegram-Bot-Api-Secret-Token": secret, "Content-Type":')
                ts += [f"  return fetch({tpath}, {opts}).then(async response => {{",
                       "    if (!response.ok) throw new Error('Request failed (' + response.status + ')');",
                       f"    return await response.json() as {res};", "  });"]
            ts.append("}")
            jargs = (["String id"] if has_id else []) + (["Object body"] if body else [])
            juri = f'http.{method}().uri("{path}"' + (', id' if has_id else '') + ')'
            if stream:
                jargs.append("java.util.function.Consumer<String> onData")
                java += [f"  public void {name}({', '.join(jargs)}) {{",
                         f"    {juri}.exchange((request, response) -> {{",
                         "      if (!response.getStatusCode().is2xxSuccessful()) throw new java.io.IOException(\"Stream unavailable\");",
                         "      var reader = new java.io.BufferedReader(new java.io.InputStreamReader(response.getBody(), java.nio.charset.StandardCharsets.UTF_8));",
                         '      reader.lines().filter(line -> line.startsWith("data:")).forEach(line -> onData.accept(line.substring(5).stripLeading()));',
                         "      return null;", "    });", "  }"]
            else:
                send = juri + (".contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body)" if body else "")
                java += [f"  public JsonNode {name}({', '.join(jargs)}) {{",
                         f"    return {send}.retrieve().body(JsonNode.class);", "  }"]
            py += ["", f"    def {name}(self"+(", id" if has_id else "")+(", body" if body else "")+"):",
                   (f'        return self.http.stream("GET", f"{path}")' if stream else
                    f'        response = self.http.{method}('+('f' if has_id else '')+f'"{path}"'+(', json=body' if body else '')+')')]
            if not stream:
                py += ["        response.raise_for_status()", "        return response.json()"]
            dargs = (["String id"] if has_id else []) + (["Object body"] if body else [])
            if secured:
                dargs.append("String secret")
            dart += [f"  Future<{'http.StreamedResponse' if stream else 'dynamic'}> {name}({', '.join(dargs)}) async {{",
                     "    final url = Uri.parse('$base"+path.replace("{id}","${Uri.encodeComponent(id)}")+"');"]
            if stream:
                dart += ["    return client.send(http.Request('GET', url));"]
            else:
                dart += [f"    final response = await client.{method}(url"+(", headers: {'Content-Type':'application/json'}, body: jsonEncode(body)" if body else "")+");",
                         "    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');",
                         "    return jsonDecode(response.body);"]
            if secured:
                dart[-3] = dart[-3].replace("'Content-Type':", "'X-Telegram-Bot-Api-Secret-Token':secret, 'Content-Type':")
            dart.append("  }")
    for dest, lines in [(f"typescript/{spec}.ts", ts), (f"java/satark/client/{cname}.java", java+["}"]),
                        (f"python/{spec}_api.py", py), (f"dart/{spec}_api.dart", dart+["}"])]:
        emit(dest, "\n".join(lines)+"\n")
