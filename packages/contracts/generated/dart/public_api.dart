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
  Future<dynamic> signIn(Object body) async {
    final url = Uri.parse('$base/api/session/login');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> account() async {
    final url = Uri.parse('$base/api/session');
    final response = await client.get(url);
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> signOut() async {
    final url = Uri.parse('$base/api/session/logout');
    final response = await client.post(url);
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> contacts() async {
    final url = Uri.parse('$base/api/contacts');
    final response = await client.get(url);
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> inviteContact(Object body) async {
    final url = Uri.parse('$base/api/contacts');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> acceptContact(String id) async {
    final url = Uri.parse('$base/api/contacts/${Uri.encodeComponent(id)}/accept');
    final response = await client.post(url);
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> revokeContact(String id) async {
    final url = Uri.parse('$base/api/contacts/${Uri.encodeComponent(id)}/revoke');
    final response = await client.post(url);
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> familyAlerts() async {
    final url = Uri.parse('$base/api/alerts/family');
    final response = await client.get(url);
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> requestFamilyAlert(Object body) async {
    final url = Uri.parse('$base/api/alerts/family');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> acknowledge(String id) async {
    final url = Uri.parse('$base/api/alerts/${Uri.encodeComponent(id)}/ack');
    final response = await client.post(url);
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> checkPayment(Object body) async {
    final url = Uri.parse('$base/api/risk/check-payment');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> pairMobileDevice(Object body) async {
    final url = Uri.parse('$base/api/mobile/devices/pair');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> revokeMobileDevice(String id) async {
    final url = Uri.parse('$base/api/mobile/devices/${Uri.encodeComponent(id)}/revoke');
    final response = await client.post(url);
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> mobileFeedback(Object body) async {
    final url = Uri.parse('$base/api/mobile/feedback');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> ingestMobileSignal(Object body) async {
    final url = Uri.parse('$base/api/mobile/signals');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> assessRisk(Object body) async {
    final url = Uri.parse('$base/api/mobile/assess');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> transcribeClip(Object body) async {
    final url = Uri.parse('$base/api/mobile/transcribe');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> reviewCall(Object body) async {
    final url = Uri.parse('$base/api/mobile/review-call');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> analyseCallClip(Object body) async {
    final url = Uri.parse('$base/api/mobile/call-clip');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> reviewRecording(Object body) async {
    final url = Uri.parse('$base/api/mobile/recording-review');
    final response = await client.post(url, headers: {'Content-Type':'application/json'}, body: jsonEncode(body));
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
  Future<dynamic> recentCalls(String id) async {
    final url = Uri.parse('$base/api/mobile/devices/${Uri.encodeComponent(id)}/calls');
    final response = await client.get(url);
    if (response.statusCode >= 400) throw StateError('HTTP ${response.statusCode}');
    return jsonDecode(response.body);
  }
}
