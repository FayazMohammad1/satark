import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:satark_mobile/main.dart';
import 'package:satark_mobile/appearance.dart';
import 'package:satark_mobile/public_api.dart';
import 'package:satark_mobile/session.dart';

void main() {
  for (final choose in [false, true]) {
    testWidgets(
      'cold shield opens picker once and sends only selected audio $choose',
      (tester) async {
        const channel = MethodChannel('org.satark.mobile/recordings');
        var taken = false;
        var reads = 0;
        final steps = <String>[];
        tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
          channel,
          (call) async {
            switch (call.method) {
              case 'takeShield':
                if (taken) return null;
                taken = true;
                return {
                  'deviceId': 'phone',
                  'callId': 'exact',
                  'shareTranscript': true,
                };
              case 'pick':
                steps.add('pick');
                return choose;
              case 'next':
                return ++reads == 1 ? Uint8List.fromList([1, 2]) : null;
              case 'shieldPost':
                final route = call.arguments['route'];
                steps.add(route);
                final body = jsonDecode(call.arguments['body']);
                if (route == 'recording-review') {
                  expect(body['callId'], 'exact');
                  expect(body['deviceId'], 'phone');
                  expect(body['shareTranscript'], true);
                  expect(body['text'], contains('test speech'));
                }
                return {
                  'status': 200,
                  'response': jsonEncode(
                    route == 'transcribe'
                        ? {'text': 'test speech'}
                        : {
                            'riskScore': 20,
                            'summary': 'Ordinary',
                            'warning': false,
                          },
                  ),
                };
            }
            return null;
          },
        );
        await tester.pumpWidget(const ProviderScope(child: SatarkApp()));
        await tester.pumpAndSettle();
        expect(
          steps,
          choose ? ['pick', 'transcribe', 'recording-review'] : ['pick'],
        );
        expect(reads, choose ? 2 : 0);
        expect(find.text('Agree & check privately'), findsNothing);
        if (choose) expect(find.text('Risk 20/100'), findsOneWidget);
        tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
          channel,
          null,
        );
      },
    );
  }

  Future<void> open(
    WidgetTester tester,
    MockClientHandler handler, {
    bool offerSetup = false,
    bool checks = false,
    bool access = true,
    List<String>? actions,
  }) async {
    var language = 'en';
    var screening = false;
    const permissions = MethodChannel('org.satark.mobile/permissions');
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
      permissions,
      (call) async {
        actions?.add(call.method);
        return switch (call.method) {
          'restorePairing' => null,
          'warningLanguage' =>
            (language = call.arguments['code'] as String).isNotEmpty,
          'requestCallScreeningRole' => screening = true,
          'permissionStatus' => {
            'language_$language': true,
            'offerSetup': offerSetup,
            'usageAccess': access,
            'contacts': false,
            'notificationAccess': false,
            'callScreening': screening,
            'callChecks': checks,
          },
          _ => true,
        };
      },
    );
    final origin = Uri.parse('https://satark.example');
    final api = PublicApi(
      origin.origin,
      SessionClient(MockClient(handler), origin),
    );
    await tester.pumpWidget(
      ProviderScope(
        overrides: [apiProvider.overrideWithValue(api)],
        child: const SatarkApp(),
      ),
    );
    expect(find.byType(SatarkMark), findsWidgets);
    await tester.enterText(find.byType(TextField).first, 'citizen');
    await tester.enterText(find.byType(TextField).last, 'synthetic-password');
    await tester.tap(find.text('Sign in'));
    await tester.pumpAndSettle();
  }

  http.Response login(String role) => http.Response(
    jsonEncode({'role': role}),
    200,
    headers: {'set-cookie': 'satark_session=test; Path=/; HttpOnly'},
  );

  testWidgets('first sign-in offers one Android setup flow', (tester) async {
    final actions = <String>[];
    await open(
      tester,
      (_) async => login('citizen'),
      offerSetup: true,
      actions: actions,
    );
    expect(actions, isNot(contains('setupAccess')));
    await tester.tap(find.text('Set up access'));
    await tester.pumpAndSettle();
    await tester.pump(const Duration(milliseconds: 500));
    await tester.pumpAndSettle();
    expect(actions.where((action) => action == 'setupAccess'), hasLength(1));
  });

  testWidgets('system night mode and optional monitoring permissions', (
    tester,
  ) async {
    tester.binding.platformDispatcher.platformBrightnessTestValue =
        Brightness.dark;
    addTearDown(
      tester.binding.platformDispatcher.clearPlatformBrightnessTestValue,
    );
    final actions = <String>[];
    await open(
      tester,
      (request) async => request.url.path.endsWith('/login')
          ? login('citizen')
          : http.Response('{"id":"phone","token":"synthetic"}', 200),
      access: false,
      actions: actions,
    );
    expect(
      Theme.of(tester.element(find.byType(NavigationBar))).brightness,
      Brightness.dark,
    );
    await tester.tap(find.text('Pair this phone to enable monitoring'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Start background monitoring'));
    await tester.pumpAndSettle();
    expect(
      actions,
      containsAllInOrder(['requestNotificationPermission', 'requestContacts']),
    );
    expect(actions, isNot(contains('requestMic')));
    expect(find.text('Choose what to monitor'), findsOneWidget);
    await tester.ensureVisible(find.text('Not now'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Not now'));
    await tester.pumpAndSettle();
    expect(find.text('Start background monitoring'), findsOneWidget);
    expect(find.text('Analyse chat'), findsOneWidget);
  });

  testWidgets(
    'compact phone can switch sections and return to the same draft',
    (tester) async {
      await tester.binding.setSurfaceSize(const Size(360, 760));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      await open(tester, (_) async => login('citizen'));
      await tester.enterText(find.byType(TextField), 'Synthetic draft');
      await tester.pumpAndSettle();
      for (final section in ['Protection', 'Settings', 'Home']) {
        await tester.tap(
          find.descendant(
            of: find.byType(NavigationBar),
            matching: find.text(section),
          ),
        );
        await tester.pumpAndSettle();
      }
      expect(find.text('Synthetic draft'), findsOneWidget);
    },
  );

  testWidgets('citizen selects Telugu without location access', (tester) async {
    await open(tester, (_) async => login('citizen'));
    await tester.tap(find.text('Settings'));
    await tester.pumpAndSettle();
    final field = find.byType(DropdownButtonFormField<String>);
    await tester.scrollUntilVisible(
      field,
      280,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.ensureVisible(field);
    await tester.pumpAndSettle();
    await tester.tap(field);
    await tester.pumpAndSettle();
    await tester.tap(find.text('తెలుగు · Telugu').last);
    await tester.pumpAndSettle();
    expect(tester.state<FormFieldState<String>>(field).value, 'te');
  });

  testWidgets(
    'a queued share opens after citizen login without reading audio',
    (tester) async {
      const inbox = MethodChannel('org.satark.mobile/recordings');
      final actions = <String>[];
      tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(inbox, (
        call,
      ) async {
        if (call.method == "takeShield") return null;
        actions.add(call.method);
        return call.method != 'pending' || !actions.contains('claim');
      });
      await open(tester, (_) async => login('citizen'));
      await tester.pumpAndSettle();
      expect(actions, ['pending', 'claim']);
      expect(find.text('Agree & check privately'), findsOneWidget);
      await tester.ensureVisible(find.text('Cancel'));
      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();
      expect(find.text('Analyse chat'), findsOneWidget);
      tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
        inbox,
        null,
      );
    },
  );

  testWidgets(
    'citizen imports text, retries analysis on the same chat and signs out',
    (tester) async {
      var imports = 0;
      var analyses = 0;
      await open(tester, (request) async {
        if (request.url.path == '/api/session/login') return login('citizen');
        expect(request.headers['cookie'], 'satark_session=test');
        if (request.url.path == '/api/conversations/import') {
          imports++;
          expect(jsonDecode(request.body), {
            'kind': 'text',
            'content': 'You: Hello',
          });
          return http.Response('{"id":"test-id"}', 200);
        }
        expect(request.url.path, '/api/conversations/test-id/analyze');
        analyses++;
        return analyses == 1
            ? http.Response('{}', 502)
            : http.Response('{"score":12}', 200);
      });
      await tester.enterText(find.byType(TextField), 'You: Hello');
      for (var attempt = 0; attempt < 2; attempt++) {
        await tester.pumpAndSettle();
        await tester.ensureVisible(find.text('Analyse chat'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Analyse chat'));
        await tester.pumpAndSettle();
      }
      expect(imports, 1);
      expect(analyses, 2);
      await tester.ensureVisible(find.text('Risk score 12/100'));
      expect(find.text('Risk score 12/100'), findsOneWidget);
      await tester.tap(find.text('Sign out'));
      await tester.pumpAndSettle();
      expect(find.text('Citizen sign-in'), findsOneWidget);
    },
  );

  testWidgets(
    'editing chat preserves pairing across monitoring start and stop',
    (tester) async {
      await open(
        tester,
        (request) async => request.url.path.endsWith('/login')
            ? login('citizen')
            : http.Response('{"id":"phone","token":"synthetic"}', 200),
      );
      await tester.tap(find.text('Pair this phone to enable monitoring'));
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField), 'You: Hello');
      for (final label in [
        'Start background monitoring',
        'Stop background monitoring',
      ]) {
        await tester.pumpAndSettle();
        await tester.ensureVisible(find.text(label));
        await tester.pumpAndSettle();
        await tester.tap(find.text(label));
        await tester.pumpAndSettle();
      }
      expect(find.text('Start background monitoring'), findsOneWidget);
    },
  );

  testWidgets(
    'AI review displays the model score and requires recording consent',
    (tester) async {
      await open(tester, (request) async {
        if (request.url.path.endsWith('/login')) return login('citizen');
        expect(request.url.path, '/api/mobile/assess');
        expect(jsonDecode(request.body)['text'], 'Test conversation');
        return http.Response('{"score":81,"reason":"deception"}', 200);
      });
      await tester.enterText(find.byType(TextField), 'Test conversation');
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.text('AI conversation review'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('AI conversation review'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Send for AI scoring'));
      await tester.pumpAndSettle();
      expect(find.textContaining('81/100'), findsOneWidget);
      await tester.drag(find.byType(ListView).last, const Offset(0, -400));
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.text('Record microphone clip'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Record microphone clip'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 400));
      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();
      expect(find.text('Stop and review'), findsNothing);
    },
  );

  testWidgets(
    'one-tap call checks start disabled and require a paired device',
    (tester) async {
      await open(tester, (_) async => login('citizen'));
      await tester.tap(find.text('Protection'));
      await tester.pumpAndSettle();
      final control = tester.widget<SwitchListTile>(
        find.widgetWithText(SwitchListTile, 'One-tap call checks'),
      );
      expect(control.value, false);
      expect(control.onChanged, isNull);
    },
  );

  testWidgets(
    'enabled call checks explain missing cellular role and refresh after approval',
    (tester) async {
      await open(tester, (_) async => login('citizen'), checks: true);
      final setup = find.text('Set up cellular calls');
      await tester.tap(find.text('Protection'));
      await tester.pumpAndSettle();
      await tester.ensureVisible(setup);
      await tester.pumpAndSettle();
      expect(
        find.textContaining('Cellular call prompts are off'),
        findsOneWidget,
      );
      await tester.tap(setup);
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 600));
      await tester.pumpAndSettle();
      expect(setup, findsNothing);
      expect(
        find.text('Satark is the cellular call screening app.'),
        findsOneWidget,
      );
    },
  );

  testWidgets('family account cannot submit a chat', (tester) async {
    await open(tester, (_) async => login('family'));
    expect(
      find.text('Use a citizen account to analyse a conversation.'),
      findsOneWidget,
    );
    expect(find.text('Analyse chat'), findsNothing);
  });

  testWidgets('expired session returns to sign-in', (tester) async {
    await open(
      tester,
      (request) async => request.url.path.endsWith('/login')
          ? login('citizen')
          : http.Response('{}', 401),
    );
    await tester.enterText(find.byType(TextField), 'Hello');
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Analyse chat'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Analyse chat'));
    await tester.pumpAndSettle();
    expect(find.text('Your session expired. Sign in again.'), findsOneWidget);
  });
}
