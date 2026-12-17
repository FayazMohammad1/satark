import 'dart:io';
import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:satark_mobile/public_api.dart';
import 'package:satark_mobile/session.dart';

void main() {
  test(
    'mobile session imports and analyses a benign synthetic chat on Compose',
    () async {
      final origin = Uri.parse('http://127.0.0.1:3000');
      final client = SessionClient(http.Client(), origin);
      addTearDown(client.close);
      final api = PublicApi(origin.origin, client);
      final account = await api.signIn({
        'username': 'citizen',
        'password': Platform.environment['PASSWORD_CITIZEN'] ?? 'citizen-demo',
      });
      expect(account['role'], 'citizen');
      final imported = await api.importChat({
        'kind': 'text',
        'content': 'You: Hello',
      });
      final result = await api.analyze(imported['id'] as String);
      expect(result['id'], imported['id']);
      expect(result['status'], 'complete');
      expect(result['frames'], hasLength(1));
      expect(result['score'], isA<int>());
      await api.signOut();
      await expectLater(api.account(), throwsA(isA<SessionExpired>()));
    },
  );

  test('a paired phone can retry call, message and payment signals', () async {
    final origin = Uri.parse('http://127.0.0.1:3000');
    final client = SessionClient(http.Client(), origin);
    addTearDown(client.close);
    final api = PublicApi(origin.origin, client);
    await api.signIn({
      'username': 'citizen2',
      'password': Platform.environment['PASSWORD_CITIZEN2'] ?? 'citizen2-demo',
    });
    final pair = await api.pairMobileDevice({'label': 'Synthetic test phone'});
    addTearDown(() => api.revokeMobileDevice(pair['id'] as String));
    final start = DateTime.now().toUtc().subtract(const Duration(seconds: 30));
    Future<Map<String, dynamic>> signal(
      int index,
      String kind,
      String source,
      String category, {
      String? sender,
      List<String> cues = const [],
      String? detail,
      String? contextSender,
    }) async {
      final response = await client.post(
        origin.resolve('/api/mobile/signals'),
        headers: {
          'Authorization': "Bearer ${pair['token']}",
          'Content-Type': 'application/json',
        },
        body: jsonEncode({
          'signalId':
              '00000000-0000-4000-8000-0000000000${index.toString().padLeft(2, '0')}',
          'senderRef': ?sender,
          'detail': ?detail,
          'contextSender': ?contextSender,
          'cues': cues,
          'kind': kind,
          'source': source,
          'riskScore': 0,
          'appCategory': category,
          'observedAt': start.add(Duration(seconds: index)).toIso8601String(),
        }),
      );
      expect(response.statusCode, 200, reason: kind);
      return jsonDecode(response.body) as Map<String, dynamic>;
    }

    final call = await signal(
      1,
      'notification_call',
      'notification_listener',
      'messaging',
    );
    expect(call['warning'], false);
    // A recording cannot be attached to a call without an identified unsaved sender.
    final missingCall = await client.post(
      origin.resolve('/api/mobile/call-clip'),
      headers: {
        'Authorization': "Bearer ${pair['token']}",
        'Content-Type': 'application/json',
      },
      body: jsonEncode({
        'callId': '00000000-0000-4000-8000-000000000001',
        'audio': 'AAAA',
      }),
    );
    expect(missingCall.statusCode, 409);
    await signal(
      0,
      'unknown_call',
      'call_screening',
      'unknown',
      sender: '20000000-0000-4000-8000-000000000000',
    );
    for (final route in ['transcribe', 'recording-review']) {
      Future<int> status(String token, String? id) async {
        final response = await http.post(
          origin.resolve('/api/mobile/$route'),
          headers: {
            'Authorization': 'Bearer $token',
            'Content-Type': 'application/json',
          },
          body: jsonEncode({'callId': id}),
        );
        return response.statusCode;
      }

      // A real owned call passes lookup. Missing English mode or device is
      // rejected before invoking a paid service.
      expect(
        await status(pair['token'], '00000000-0000-4000-8000-000000000000'),
        route == 'transcribe' ? 400 : 403,
      );
      expect(await status('invalid', null), 401);
      expect(await status(pair['token'], null), 400);
      expect(
        await status(pair['token'], '00000000-0000-4000-8000-000000000001'),
        409,
      );
    }
    final message = await signal(
      2,
      'notification_event',
      'notification_listener',
      'messaging',
    );
    expect(message['warning'], false);
    expect(
      await signal(
        1,
        'notification_call',
        'notification_listener',
        'messaging',
      ),
      call,
    );
    final payment = await signal(
      3,
      'app_foreground',
      'usage_access',
      'payment',
    );
    expect(payment['warning'], false);
    expect(payment['riskScore'], 0);
    const stranger = '10000000-0000-4000-8000-000000000001';
    const other = '10000000-0000-4000-8000-000000000002';
    Future<Map<String, dynamic>> messageFrom(
      int id,
      String? sender,
      List<String> cues,
    ) => signal(
      id,
      'notification_event',
      'notification_listener',
      'messaging',
      sender: sender,
      cues: cues,
    );
    Future<Map<String, dynamic>> openPayment(int id) =>
        signal(id, 'app_foreground', 'usage_access', 'payment');
    await signal(
      4,
      'unknown_call',
      'call_screening',
      'unknown',
      sender: stranger,
    );
    expect((await openPayment(5))['riskScore'], 0);
    final first = await messageFrom(6, stranger, ['isolation']);
    expect(first['reason'], 'Waiting for another incoming message.');
    expect(first['warning'], false);
    await messageFrom(7, other, ['payment_ask']);
    expect((await openPayment(8))['warning'], false);
    await messageFrom(9, stranger, ['reply']);
    await messageFrom(10, stranger, ['payment_ask']);
    await messageFrom(11, null, []);
    expect((await openPayment(12))['riskScore'], 0);
    await messageFrom(13, stranger, []);
    final warning = await openPayment(14);
    expect(warning['riskScore'], 63);
    expect(warning['warning'], true);
    expect(warning['reason'], contains('a message asked for secrecy'));
    expect(warning['reason'], contains('the citizen replied'));
    expect(warning['reason'], contains('a payment app opened'));
    Future<int> feedback(
      String choice, {
      String? token,
      String suffix = '14',
    }) async {
      final response = await http.post(
        origin.resolve('/api/mobile/feedback'),
        headers: {
          'Authorization': "Bearer ${token ?? pair['token']}",
          'Content-Type': 'application/json',
        },
        body: jsonEncode({
          'signalId': '00000000-0000-4000-8000-0000000000$suffix',
          'choice': choice,
        }),
      );
      return response.statusCode;
    }

    expect(await feedback('known', token: 'invalid'), 401);
    expect(await feedback('genuine', suffix: '13'), 404);
    expect(await feedback('ignore'), 400);
    for (final choice in ['scam', 'known', 'genuine', 'unsure']) {
      expect(await feedback(choice), 200);
    }
    const peer = '10000000-0000-4000-8000-000000000008';
    await signal(
      61,
      'notification_event',
      'notification_listener',
      'messaging',
      sender: peer,
      detail: 'wa,request:Telegram',
    );
    await messageFrom(62, stranger, []);
    await signal(63, 'app_foreground', 'usage_access', 'other');
    Future<Map<String, dynamic>> opened(int i, String app) => signal(
      i,
      'app_foreground',
      'usage_access',
      'messaging',
      detail: 'opened:$app',
      contextSender: peer,
    );
    expect((await opened(64, 'Skype'))['warning'], false);
    final linked = await opened(65, 'Telegram');
    expect(linked['warning'], true);
    expect(
      linked['reason'],
      contains(
        'On WhatsApp, the sender asked to open Telegram. The user then opened Telegram.',
      ),
    );
    expect((await opened(66, 'Telegram'))['warning'], false);
    await signal(
      67,
      'notification_event',
      'notification_listener',
      'messaging',
      sender: peer,
      detail: 'sms,request:PhonePe',
    );
    await signal(68, 'app_foreground', 'usage_access', 'other');
    await messageFrom(69, stranger, []);
    final linkedPayment = await signal(
      70,
      'app_foreground',
      'usage_access',
      'payment',
      detail: 'opened:PhonePe',
      contextSender: peer,
    );
    expect(linkedPayment['warning'], true);
    expect(linkedPayment['reason'], contains('On SMS'));
    expect(linkedPayment['reason'], contains('No payment is confirmed.'));
    expect((await openPayment(15))['warning'], false);
    expect(await openPayment(14), warning);
    await messageFrom(16, stranger, ['reply_declined']);
    expect((await openPayment(17))['riskScore'], 58);
    await messageFrom(18, stranger, ['reply_intent']);
    expect((await openPayment(19))['riskScore'], 68);
    const third = '10000000-0000-4000-8000-000000000003';
    final single = await messageFrom(20, third, [
      'authority',
      'isolation',
      'payment_ask',
    ]);
    expect(single['warning'], false);
    await messageFrom(21, third, ['reply']);
    expect((await openPayment(22))['warning'], false);
    expect((await messageFrom(23, third, ['fear_or_reward']))['warning'], true);
    expect(
      (await signal(
        24,
        'app_foreground',
        'usage_access',
        'other',
        detail: 'remote',
        contextSender: third,
      ))['warning'],
      false,
    );
    expect(
      (await signal(
        25,
        'verification_event',
        'notification_listener',
        'other',
        contextSender: stranger,
      ))['reason'],
      'No eligible sender.',
    );
    expect(
      (await signal(
        26,
        'verification_event',
        'notification_listener',
        'other',
        contextSender: third,
      ))['reason'],
      'Activity recorded.',
    );
  });
}
