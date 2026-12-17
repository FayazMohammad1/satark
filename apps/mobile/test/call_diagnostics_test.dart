import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:satark_mobile/call_diagnostics.dart';

void main() {
  const channel = MethodChannel('test/callPreview');
  testWidgets(
    'muted call shows signal quality and offers manual import without a score',
    (tester) async {
      tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
        channel,
        (call) async => {
          'remainingMs': 900000,
          'source': 'Cellular',
          'durationMs': 45100,
          'result': 'Too little sound to check.',
          'muteStatus': 'Android muted part of the clip',
          'mutedMs': 45000,
          'unknownMs': 0,
          'soundMs': 100,
          'trigger': 'Cellular line idle',
        },
      );
      bool? picked;
      await tester.pumpWidget(
        MaterialApp(
          home: Builder(
            builder: (context) => TextButton(
              onPressed: () async {
                picked = await showDialog<bool>(
                  context: context,
                  builder: (_) => const CallDiagnosticsDialog(
                    deviceId: 'paired',
                    channel: channel,
                  ),
                );
              },
              child: const Text('Open'),
            ),
          ),
        ),
      );
      await tester.tap(find.text('Open'));
      await tester.pumpAndSettle();
      expect(find.text('Estimated muted time · 45.0 s'), findsOneWidget);
      expect(find.text('Sound above threshold · 0.1 s'), findsOneWidget);
      expect(find.text('No upload started'), findsOneWidget);
      expect(find.textContaining('/100'), findsNothing);
      final action = find.text('Review saved recording');
      await tester.ensureVisible(action);
      await tester.pumpAndSettle();
      await tester.tap(action);
      await tester.pumpAndSettle();
      expect(picked, true);
    },
  );

  for (final clear in [false, true]) {
    testWidgets(
      'private low score preview counts distinct labels and ${clear ? "clears" : "expires"}',
      (tester) async {
        bool cleared = false;
        tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
          channel,
          (call) async {
            if (call.method == 'clearCallPreview') {
              cleared = true;
              return true;
            }
            expect(call.arguments['deviceId'], 'paired');
            return {
              'remainingMs': 5000,
              'source': 'Cellular',
              'result': 'Ordinary · Score 0/100',
              'summary': 'Discussed lunch.',
              'trigger': 'Cellular line idle',
              'durationMs': 30100,
              'muteStatus': 'No Android mute detected',
              'started': 1000,
              'submitted': 31100,
              'scoringStarted': '2026-12-15T10:21:49.123Z',
              'transcript':
                  'Speaker 0: Lunch?\nSpeaker 1: Yes.\nSpeaker 0: Great.',
            };
          },
        );
        await tester.pumpWidget(
          MaterialApp(
            home: Builder(
              builder: (context) => TextButton(
                onPressed: () => showDialog<void>(
                  context: context,
                  builder: (_) => const CallDiagnosticsDialog(
                    deviceId: 'paired',
                    channel: channel,
                  ),
                ),
                child: const Text('Open'),
              ),
            ),
          ),
        );
        await tester.tap(find.text('Open'));
        await tester.pumpAndSettle();
        for (final value in [
          'Score 0/100',
          '30.1 s',
          'Cellular line idle',
          'AI score requested',
          'Distinct speaker labels · 2',
          'Lunch?',
          'Discussed lunch.',
        ]) {
          expect(find.textContaining(value), findsOneWidget);
        }
        if (clear) {
          await tester.ensureVisible(find.text('Clear preview'));
          await tester.tap(find.text('Clear preview'));
        } else {
          await tester.pump(const Duration(seconds: 6));
        }
        await tester.pumpAndSettle();
        expect(cleared, clear);
        expect(find.textContaining('Lunch?'), findsNothing);
      },
    );
  }
}
