import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'session.dart';

class ConversationReview extends ConsumerStatefulWidget {
  const ConversationReview({
    super.key,
    required this.initialText,
    this.deviceId,
    this.chooseRecording = false,
  });
  final String? deviceId;
  final bool chooseRecording;
  final String initialText;

  @override
  ConsumerState<ConversationReview> createState() => _ConversationReviewState();
}

class _ConversationReviewState extends ConsumerState<ConversationReview> {
  static const channel = MethodChannel('org.satark.mobile/permissions');
  late final text = TextEditingController(text: widget.initialText);
  final summary = TextEditingController();
  String? reviewId;
  bool englishSpeakers = true;
  bool shareTranscript = false;
  bool busy = false;
  bool recording = false;
  Timer? timeout;
  String? status;

  @override
  void initState() {
    super.initState();
    if (widget.chooseRecording) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) run(pickClip);
      });
    }
    channel.setMethodCallHandler((call) async {
      if (!mounted || !recording) return;
      if (call.method == 'stopFromShortcut') await run(stop);
      if (call.method == 'cellState') {
        setState(() => status = call.arguments as String);
      }
    });
  }

  @override
  void dispose() {
    channel.setMethodCallHandler(null);
    timeout?.cancel();
    if (recording) channel.invokeMethod<bool>('discardClip');
    summary.dispose();
    text.dispose();
    super.dispose();
  }

  Future<void> run(Future<void> Function() operation) async {
    if (busy) return;
    setState(() {
      busy = true;
      status = null;
    });
    try {
      await operation();
    } on PlatformException catch (error) {
      status = error.message;
    } on SessionExpired {
      status = 'Session expired. Sign out and sign in again.';
    } catch (error) {
      status = error.toString().contains('HTTP 503')
          ? 'Provider unavailable. Check server API keys and restart Compose.'
          : 'Review failed. Check the connection, provider and input.';
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<bool> confirm(String title, String message, String action) async =>
      await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          title: Text(title),
          content: Text(message),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: const Text('Cancel'),
            ),
            FilledButton(
              onPressed: () => Navigator.pop(context, true),
              child: Text(action),
            ),
          ],
        ),
      ) ??
      false;

  Future<void> start() async {
    if (!await confirm(
      'Record up to 150 seconds?',
      'Confirm everyone agrees to recording. The microphone stays active if you switch apps. Stop from the notification or Satark. During calls the device may capture only your side or silence.',
      'Everyone agrees',
    )) {
      return;
    }
    if (await channel.invokeMethod<bool>('requestMic') != true) {
      status = 'Microphone permission is required.';
      return;
    }
    if (!mounted) return;
    await channel.invokeMethod<bool>('recordClip');
    if (!mounted) {
      await channel.invokeMethod<bool>('discardClip');
      return;
    }
    recording = true;
    timeout = Timer(const Duration(seconds: 150), () {
      if (mounted && recording) run(stop);
    });
  }

  Future<void> stop() async {
    timeout?.cancel();
    recording = false;
    await transcribe(await channel.invokeMethod<String>('takeClip'));
  }

  Future<void> pickClip() async {
    await transcribe(await channel.invokeMethod<String>('pickClip'));
  }

  Future<void> transcribe(String? clip) async {
    if (!mounted || clip == null) return;
    if (!await confirm(
      'Send audio to Sarvam?',
      'Confirm everyone agrees to cloud transcription. The transcript replaces the text here. You can edit it before AI scoring.',
      'Transcribe',
    )) {
      return;
    }
    if (!mounted) return;
    final response = await ref.read(apiProvider).transcribeClip({
      'audio': clip,
      'englishSpeakers': englishSpeakers,
    });
    if (mounted) {
      text.text = response['text'] as String;
      reviewId = null;
      shareTranscript = false;
      summary.clear();
    }
  }

  Future<void> score() async {
    if (text.text.trim().isEmpty || text.text.length > 16000) {
      status = 'Enter between 1 and 16,000 characters.';
      return;
    }
    final verdict = await ref.read(apiProvider).assessRisk({'text': text.text});
    if (!mounted) return;
    summary.text = verdict['summary'] as String? ?? '';
    reviewId = newSignalId();
    final score = verdict['score'] as int;
    final reason = (verdict['reason'] as String).replaceAll('_', ' ');
    status =
        '${score >= 60 ? "Pause and check. " : ""}AI risk score $score/100 · $reason';
  }

  Future<void> shareCall() async {
    if (summary.text.trim().isEmpty) {
      status = 'Add a short summary first.';
      return;
    }
    final disclosure = shareTranscript
        ? 'Your reviewed transcript will be included in the alert. '
        : '';
    if (!await confirm(
      'Review the latest unsaved call?',
      '${disclosure}Confirm this transcript belongs to the last unsaved call detected in the past 30 minutes. Satark will rescore it. At 60 or above, your active family contacts receive the edited summary and activity timeline.',
      'Score and alert',
    )) {
      return;
    }
    if (!mounted) return;
    try {
      final result = await ref.read(apiProvider).reviewCall({
        'deviceId': widget.deviceId,
        'signalId': reviewId,
        'text': text.text,
        'summary': summary.text.trim(),
        'shareTranscript': shareTranscript,
      });
      final warned = result['warning'] == true;
      status = warned
          ? 'High risk. Alert issued to active family contacts.'
          : 'Below the alert threshold.';
      status = "${result['reason']} $status";
      final checkedId = reviewId;
      reviewId = null;
      if (warned) {
        await channel.invokeMethod<bool>('callWarning', {
          'signalId': checkedId,
          'reason': result['reason'],
        });
      }
    } on StateError catch (error) {
      if (!error.message.contains('409')) rethrow;
      status =
          'No unsaved call detected in the last 30 minutes. Check monitoring and call access.';
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('AI conversation review')),
    body: SafeArea(
      child: ListView(
        padding: const EdgeInsets.all(20),
        children: [
          const Text(
            'Paste a chat or a call transcript. Identify your replies with “You”. Remove private details before sending.',
          ),
          TextField(
            controller: text,
            enabled: !busy && !recording,
            minLines: 5,
            maxLines: 12,
            maxLength: 16000,
            decoration: const InputDecoration(
              labelText: 'Conversation or transcript',
            ),
            onChanged: (_) => setState(() {
              status = null;
              reviewId = null;
              shareTranscript = false;
              summary.clear();
            }),
          ),
          if (status != null)
            Text(status!, style: Theme.of(context).textTheme.titleMedium),
          if (busy) const LinearProgressIndicator(),
          if (recording) ...[
            const Text('Recording microphone · 150 second limit'),
            FilledButton(
              onPressed: busy ? null : () => run(stop),
              child: const Text('Stop and review'),
            ),
            TextButton(
              onPressed: busy
                  ? null
                  : () => run(() async {
                      timeout?.cancel();
                      recording = false;
                      await channel.invokeMethod<bool>('discardClip');
                    }),
              child: const Text('Discard recording'),
            ),
          ] else ...[
            const Text(
              'Scoring sends this text through Satark to the configured AI provider. The result is private to this screen.',
            ),
            FilledButton(
              onPressed: busy ? null : () => run(score),
              child: const Text('Send for AI scoring'),
            ),
            if (reviewId != null) ...[
              TextField(
                controller: summary,
                enabled: !busy,
                minLines: 2,
                maxLines: 5,
                maxLength: 350,
                decoration: const InputDecoration(
                  labelText: 'Check the AI summary before sharing',
                ),
              ),
              if (widget.deviceId != null)
                CheckboxListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text(
                    'Include reviewed transcript in the family alert',
                  ),
                  subtitle: const Text(
                    'Check speaker names and remove private details. Confirm everyone agrees to sharing.',
                  ),
                  value: shareTranscript,
                  onChanged: busy
                      ? null
                      : (value) =>
                            setState(() => shareTranscript = value == true),
                ),
              if (widget.deviceId != null)
                OutlinedButton(
                  onPressed: busy ? null : () => run(shareCall),
                  child: const Text(
                    'Review last unsaved call for family alert',
                  ),
                )
              else
                const Text('Pair this phone to enable call alerts.'),
            ],
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('Translate to English and separate speakers'),
              subtitle: const Text(
                'Check the numbered speakers and edit their labels to Caller or Receiver before sharing.',
              ),
              value: englishSpeakers,
              onChanged: busy
                  ? null
                  : (value) => setState(() => englishSpeakers = value),
            ),
            OutlinedButton(
              onPressed: busy ? null : () => run(start),
              child: const Text('Record microphone clip'),
            ),
            OutlinedButton(
              onPressed: busy ? null : () => run(pickClip),
              child: const Text('Choose WAV or M4A'),
            ),
            const Text(
              'Use short clips under 5.5 MB. Sarvam detects the spoken language.',
            ),
            ExpansionTile(
              title: const Text('Optional call controls'),
              children: [
                TextButton(
                  onPressed: busy
                      ? null
                      : () => run(() async {
                          final allowed = await channel.invokeMethod<bool>(
                            'phonePermission',
                          );
                          status = allowed == true
                              ? 'Cellular status enabled during recording.'
                              : 'Cellular status unavailable.';
                        }),
                  child: const Text(
                    'Show cellular call state during recording',
                  ),
                ),
                TextButton(
                  onPressed: busy
                      ? null
                      : () => channel.invokeMethod<bool>('shortcutSettings'),
                  child: const Text(
                    'Set up accessibility shortcut to stop recording',
                  ),
                ),
              ],
            ),
          ],
        ],
      ),
    ),
  );
}
