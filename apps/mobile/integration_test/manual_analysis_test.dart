import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:integration_test/integration_test.dart';
import 'package:satark_mobile/main.dart' as app;

void main() {
  IntegrationTestWidgetsFlutterBinding.ensureInitialized();

  testWidgets('citizen analyses a synthetic chat through the running backend', (
    tester,
  ) async {
    app.main();
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField).first, 'citizen');
    await tester.enterText(
      find.byType(TextField).last,
      const String.fromEnvironment(
        'PASSWORD_CITIZEN',
        defaultValue: 'citizen-demo',
      ),
    );
    await tester.testTextInput.receiveAction(TextInputAction.done);
    await tester.ensureVisible(find.text('Sign in'));
    await tester.tap(find.text('Sign in'));
    await waitFor(tester, find.text('Analyse chat'));
    await tester.enterText(find.byType(TextField), 'You: Hello');
    await tester.ensureVisible(find.text('Analyse chat'));
    await tester.tap(find.text('Analyse chat'));
    await waitFor(tester, find.text('Risk score 0/100'));
    await tester.tap(find.text('Sign out'));
    await waitFor(tester, find.text('Citizen sign-in'));
  });
}

Future<void> waitFor(WidgetTester tester, Finder target) async {
  final deadline = DateTime.now().add(const Duration(seconds: 45));
  do {
    await tester.pump(const Duration(milliseconds: 200));
    if (target.evaluate().isNotEmpty) return;
  } while (DateTime.now().isBefore(deadline));
  expect(target, findsOneWidget);
}
