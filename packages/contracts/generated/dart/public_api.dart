import 'dart:convert';
import 'package:http/http.dart' as http;
class PublicApi {
  final String base;
  final http.Client client;
  PublicApi(this.base, this.client);
  Future<dynamic> importChat(Object body) async {
    final url = Uri.parse('$base/api/conversations/import');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> analyze(String id) async {
    final url = Uri.parse('$base/api/conversations/${Uri.encodeComponent(id)}/analyze');
    final response = await client.post(url);
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<http.StreamedResponse> stream(String id) async {
    final url = Uri.parse('$base/api/conversations/${Uri.encodeComponent(id)}/stream');
    return client.send(http.Request('GET', url));
  }
  Future<dynamic> health() async {
    final url = Uri.parse('$base/api/health');
    final response = await client.get(url);
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> telegram(Object body, String secret) async {
    final url = Uri.parse('$base/webhooks/telegram');
    final response = await client.post(url, headers: {'X-Telegram-Bot-Api-Secret-Token':secret, 'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
}
