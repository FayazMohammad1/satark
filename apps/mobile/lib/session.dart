import 'dart:convert';
import 'dart:io';
import 'dart:math';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:http/http.dart' as http;

import 'public_api.dart';

final apiProvider = Provider<PublicApi>((ref) {
  const configured = String.fromEnvironment('SATARK_ORIGIN');
  final origin = Uri.parse(
    configured.isNotEmpty
        ? configured
        : Platform.isAndroid
        ? 'http://10.0.2.2:3000'
        : 'http://127.0.0.1:3000',
  );
  final local = ['10.0.2.2', '127.0.0.1', 'localhost'].contains(origin.host);
  if (origin.scheme != 'https' &&
      !(kDebugMode && local && origin.scheme == 'http')) {
    throw StateError('Configure an HTTPS Satark origin for this build.');
  }
  final client = SessionClient(http.Client(), origin);
  ref.onDispose(client.close);
  return PublicApi(origin.origin, client);
});

class SessionExpired implements Exception {}

class LoginRejected implements Exception {}

class ServerUnavailable implements Exception {
  ServerUnavailable(this.statusCode);

  final int statusCode;
}

class SessionClient extends http.BaseClient {
  SessionClient(this.transport, this.origin);

  final http.Client transport;
  final Uri origin;
  String? _cookie;

  @override
  Future<http.StreamedResponse> send(http.BaseRequest request) async {
    if (request.url.origin != origin.origin) {
      throw StateError('Unexpected Satark origin');
    }
    request.followRedirects = false;
    final login = request.url.path == '/api/session/login';
    if (login) _cookie = null;
    if (_cookie != null) request.headers['Cookie'] = _cookie!;
    final response = await transport.send(request);
    if (request.url.path == '/api/session/login' &&
        response.statusCode == 401) {
      await response.stream.drain<void>();
      throw LoginRejected();
    }
    if (request.url.path == '/api/session/login' &&
        response.statusCode >= 500) {
      await response.stream.drain<void>();
      throw ServerUnavailable(response.statusCode);
    }
    if (response.statusCode == 401 ||
        request.url.path == '/api/session/logout') {
      _cookie = null;
    }
    if (response.statusCode == 401 && !login) {
      await response.stream.drain<void>();
      throw SessionExpired();
    }
    if (login && response.statusCode == 200) {
      final header = response.headers['set-cookie'];
      final cookie = header == null ? null : Cookie.fromSetCookieValue(header);
      if (cookie == null ||
          cookie.name != 'satark_session' ||
          cookie.value.isEmpty) {
        await response.stream.drain<void>();
        throw StateError('Missing session cookie');
      }
      _cookie = '${cookie.name}=${cookie.value}';
    }
    return response;
  }

  @override
  void close() => transport.close();
}

Future<void> submitTestSignal(PublicApi api, String token) async {
  final client = api.client;
  final response = await client.post(
    Uri.parse('${api.base}/api/mobile/signals'),
    headers: {
      'Content-Type': 'application/json',
      'Authorization': 'Bearer $token',
    },
    body: jsonEncode({
      'signalId': newSignalId(),
      'kind': 'app_foreground',
      'source': 'manual',
      'observedAt': DateTime.now().toUtc().toIso8601String(),
      'riskScore': 0,
      'appCategory': 'unknown',
    }),
  );
  if (response.statusCode >= 400) {
    throw ServerUnavailable(response.statusCode);
  }
}

String newSignalId() {
  final random = Random.secure();
  final bytes = List<int>.generate(16, (_) => random.nextInt(256));
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  final hex = bytes
      .map((byte) => byte.toRadixString(16).padLeft(2, '0'))
      .join();
  return '${hex.substring(0, 8)}-${hex.substring(8, 12)}-'
      '${hex.substring(12, 16)}-${hex.substring(16, 20)}-'
      '${hex.substring(20)}';
}
