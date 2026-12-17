import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:satark_mobile/public_api.dart';
import 'package:satark_mobile/session.dart';
import 'package:satark_mobile/recording_review.dart';

void main() {
  for (final linked in [false, true]) {
    testWidgets(
      'recording review confirms before reading, joins two parts and scopes sharing $linked',
      (tester) async {
        var reads = 0;
        var uploads = 0;
        var reviews = 0;
        tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
          recordings,
          (call) async {
            if (call.method == 'next') {
              return ++reads <= 2 ? Uint8List.fromList([1, 2]) : null;
            }
            return true;
          },
        );
        final client = MockClient((req) async {
          if (req.url.path.endsWith('/calls')) {
            return http.Response(
              '[{"callId":"original","kind":"unknown_call","time":"2026-12-15T09:00:00Z"}]',
              200,
            );
          }
          if (req.url.path.endsWith('/transcribe')) {
            uploads++;
            return http.Response(
              jsonEncode({'text': 'Speaker 0: part $uploads'}),
              200,
            );
          }
          final body = jsonDecode(req.body);
          expect(body['callId'], linked ? 'original' : null);
          expect(body['shareTranscript'], false);
          expect(body['text'], contains('part 1\nPart 2'));
          expect(body['text'], contains('part 2'));
          reviews++;
          return http.Response(
            '{"riskScore":2,"warning":false,"summary":"Lunch"}',
            200,
          );
        });
        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              apiProvider.overrideWithValue(
                PublicApi('https://example.test', client),
              ),
            ],
            child: const MaterialApp(home: RecordingReview(deviceId: 'paired')),
          ),
        );
        await tester.pumpAndSettle();
        expect(reads, 0);
        if (linked) {
          await tester.tap(find.byType(DropdownButtonFormField<String>));
          await tester.pumpAndSettle();
          await tester.tap(find.textContaining('Cellular ·').last);
          await tester.pumpAndSettle();
        }
        final action = find.text(
          linked
              ? 'Agree & check for family alerts'
              : 'Agree & check privately',
        );
        await tester.ensureVisible(action);
        await tester.tap(action);
        await tester.pumpAndSettle();
        expect(uploads, 2);
        expect(reviews, 1);
        expect(find.text('Risk 2/100'), findsOneWidget);
      },
    );
  }
}
