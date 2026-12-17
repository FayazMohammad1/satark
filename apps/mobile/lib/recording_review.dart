import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'session.dart';

const recordings = MethodChannel('org.satark.mobile/recordings');

class RecordingReview extends ConsumerStatefulWidget {
  const RecordingReview({
    super.key,
    required this.deviceId,
    this.shieldCall,
    this.shareText = false,
  });
  final String? shieldCall;
  final bool shareText;
  final String? deviceId;
  @override
  ConsumerState<RecordingReview> createState() => _RecordingReviewState();
}

class _RecordingReviewState extends ConsumerState<RecordingReview> {
  final parts = <String>[];
  final requestId = newSignalId();
  List<dynamic> calls = [];
  String? callId, error, progress;
  bool loading = true,
      includeText = false,
      started = false,
      finished = false,
      fatal = false;
  bool busy = false, aborted = false, speech = false;
  Uint8List? pending;
  Map<String, dynamic>? result;
  int skipped = 0;

  @override
  void initState() {
    super.initState();
    callId = widget.shieldCall;
    if (callId == null) {
      fetchCalls();
    } else {
      includeText = widget.shareText;
      started = true;
      loading = false;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) analyse();
      });
    }
  }

  Future<void> fetchCalls() async {
    try {
      if (widget.deviceId != null) {
        calls =
            await ref.read(apiProvider).recentCalls(widget.deviceId!) as List;
      }
    } catch (_) {
      error =
          'Could not load recent calls. Check your connection or continue privately.';
    } finally {
      if (mounted) setState(() => loading = false);
    }
  }

  @override
  void dispose() {
    aborted = true;
    recordings.invokeMethod<bool>('close');
    super.dispose();
  }

  String stamp(dynamic call) {
    final when = DateTime.parse(
      call['time'],
    ).toLocal().toString().substring(0, 19);
    return '${call["kind"] == "unknown_call" ? "Cellular" : "WhatsApp"} · $when';
  }

  Future<dynamic> post(String route, Map<String, dynamic> body) async {
    if (widget.shieldCall == null) {
      final api = ref.read(apiProvider);
      return route == 'transcribe'
          ? api.transcribeClip(body)
          : api.reviewRecording(body);
    }
    final reply = await recordings.invokeMapMethod<String, dynamic>(
      'shieldPost',
      {'route': route, 'body': jsonEncode(body)},
    );
    final status = reply?['status'];
    if (status == 409) {
      throw PlatformException(
        code: 'missing',
        message:
            'Satark could not match this call. Check the connection and use Review a saved call.',
      );
    }
    if (status == 401 || status == 403) {
      throw PlatformException(
        code: 'pair',
        message: 'Pair this phone again to check recordings.',
      );
    }
    if (status != 200) throw StateError('HTTP $status');
    return jsonDecode(reply!['response']);
  }

  Future<void> analyse() async {
    if (busy) return;
    setState(() {
      busy = true;
      started = true;
      error = null;
    });
    try {
      while (!finished && !aborted) {
        setState(() => progress = 'Reading part ${parts.length + 1}…');
        pending ??= await recordings.invokeMethod<Uint8List>('next');
        if (aborted) return;
        if (pending == null) {
          finished = true;
          break;
        }
        final number = parts.length + 1;
        setState(
          () => progress =
              'Transcribing part $number · starts at ${(number - 1) * 2} min',
        );
        String line;
        try {
          final response = await post('transcribe', {
            'audio': base64Encode(pending!),
            'englishSpeakers': true,
          });
          line = response['text'] as String;
          speech = true;
        } on StateError catch (e) {
          if (!e.message.contains('HTTP 422')) rethrow;
          line = '[No usable speech returned for this part]';
          skipped++;
        }
        if (aborted) return;
        parts.add('Part $number · ${(number - 1) * 2} min\n$line');
        pending = null;
        if (parts.join('\n').length > 160000) {
          fatal = true;
          setState(
            () => error =
                'Transcript exceeds 160,000 characters. Choose a shorter recording.',
          );
          return;
        }
      }
      if (aborted) return;
      if (!speech) {
        fatal = true;
        setState(
          () => error =
              'No usable speech in this recording. No score or family alert.',
        );
        return;
      }
      setState(() => progress = 'Assessing the combined transcript…');
      final decision =
          await post('recording-review', {
                'signalId': requestId,
                'text': parts.join('\n'),
                if (callId != null) 'deviceId': widget.deviceId,
                if (callId != null) 'callId': callId,
                'shareTranscript': callId != null && includeText,
              })
              as Map<String, dynamic>;
      if (aborted) return;
      setState(() => result = decision);
      if (decision['warning'] == true) {
        try {
          await const MethodChannel(
            'org.satark.mobile/permissions',
          ).invokeMethod<bool>('callWarning', {
            if (callId != null) 'signalId': requestId,
            'callId': ?callId,
            'reason':
                'Recording risk ${decision["riskScore"]}/100. Verify the request before paying.',
          });
        } on PlatformException {
          /* The decision is still visible here. */
        }
      }
    } on SessionExpired {
      fatal = true;
      error = 'Session expired. Sign in again and reshare the recording.';
    } on PlatformException catch (e) {
      fatal = true;
      error = e.message ?? 'Unable to read audio.';
    } catch (_) {
      error = finished
          ? 'Scoring could not be confirmed. Retry with the same transcript.'
          : 'Part ${parts.length + 1} failed. Retry to continue from this part.';
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final decision = result;
    return PopScope(
      canPop: !busy,
      child: Scaffold(
        appBar: AppBar(title: const Text('Recording review')),
        body: SafeArea(
          child: ListView(
            padding: const EdgeInsets.all(20),
            children: [
              if (!started) ...[
                Text(
                  'Choose where this review belongs',
                  style: Theme.of(context).textTheme.titleLarge,
                ),
                const SizedBox(height: 12),
                const Text(
                  'Choose a matching unsaved call from the past 24 hours only if you recognise its time. Otherwise keep this review private.',
                ),
                if (loading)
                  const LinearProgressIndicator()
                else
                  DropdownButtonFormField<String>(
                    initialValue: '',
                    isExpanded: true,
                    items: [
                      const DropdownMenuItem(
                        value: '',
                        child: Text('Private · no family alert'),
                      ),
                      for (final call in calls)
                        DropdownMenuItem(
                          value: call['callId'] as String,
                          child: Text(stamp(call)),
                        ),
                    ],
                    onChanged: (id) => setState(() {
                      callId = id == '' ? null : id;
                      includeText = false;
                    }),
                  ),
                if (callId != null) ...[
                  const Text(
                    'At 60/100 or above, active family contacts receive the summary in this call’s activity thread. Related activity will help assess the recording.',
                  ),
                  CheckboxListTile(
                    contentPadding: EdgeInsets.zero,
                    value: includeText,
                    onChanged: (v) => setState(() => includeText = v ?? false),
                    title: const Text(
                      'Also share the English transcript at high risk',
                    ),
                  ),
                ],
                const SizedBox(height: 20),
                const Text(
                  'Confirm everyone agrees to sending this recording in two-minute parts to Sarvam for English transcription and the combined text to Gemini for scoring. Allow up to one hour of audio. Keep Satark open.',
                ),
                const SizedBox(height: 12),
                FilledButton(
                  onPressed: loading ? null : analyse,
                  child: Text(
                    callId == null
                        ? 'Agree & check privately'
                        : 'Agree & check for family alerts',
                  ),
                ),
                TextButton(
                  onPressed: () => Navigator.pop(context),
                  child: const Text('Cancel'),
                ),
              ],
              if (busy) ...[
                const LinearProgressIndicator(),
                Text(progress ?? 'Preparing…'),
                if (!finished)
                  TextButton(
                    onPressed: () {
                      aborted = true;
                      setState(() => busy = false);
                      Navigator.pop(context);
                    },
                    child: const Text('Stop after current request'),
                  ),
              ],
              if (error != null)
                Text(
                  error!,
                  style: TextStyle(color: Theme.of(context).colorScheme.error),
                ),
              if (!busy && started && decision == null && !fatal)
                FilledButton(onPressed: analyse, child: const Text('Retry')),
              if (decision != null) ...[
                Text(
                  'Risk ${decision["riskScore"]}/100',
                  style: Theme.of(context).textTheme.headlineMedium,
                ),
                Text(decision['summary'] ?? decision['reason']),
                const SizedBox(height: 12),
                Text(
                  callId == null
                      ? 'Private review. No family alert.'
                      : decision['warning'] == true
                      ? 'Alert available to active family contacts.'
                      : 'Below 60. No new family alert.',
                ),
              ],
              if (skipped > 0)
                Text(
                  'Incomplete transcript · $skipped part(s) had no usable speech.',
                ),
              if (parts.isNotEmpty) ...[
                const Divider(),
                const Text(
                  'English transcript · speaker labels can change between parts.',
                ),
                for (final part in parts)
                  Padding(
                    padding: const EdgeInsets.only(top: 16),
                    child: Text(part),
                  ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}
