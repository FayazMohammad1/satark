import 'dart:convert';
import 'package:http/http.dart' as http;
class InternalApi {
  final String base;
  final http.Client client;
  InternalApi(this.base, this.client);
  Future<dynamic> normalize(Object body) async {
    final url = Uri.parse('$base/internal/normalize');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> label(Object body) async {
    final url = Uri.parse('$base/internal/label');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> health() async {
    final url = Uri.parse('$base/internal/health');
    final response = await client.get(url);
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> assessRisk(Object body) async {
    final url = Uri.parse('$base/internal/assess');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> transcribeClip(Object body) async {
    final url = Uri.parse('$base/internal/transcribe');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
}
