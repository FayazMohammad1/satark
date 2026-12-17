import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

class CallDiagnosticsDialog extends StatefulWidget {
  const CallDiagnosticsDialog({
    super.key,
    required this.deviceId,
    required this.channel,
  });
  final String deviceId;
  final MethodChannel channel;

  @override
  State<CallDiagnosticsDialog> createState() => _CallDiagnosticsDialogState();
}

class _CallDiagnosticsDialogState extends State<CallDiagnosticsDialog>
    with WidgetsBindingObserver {
  Map<String, dynamic>? report;
  Timer? expiry;
  bool loading = true;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    load();
  }

  Future<void> load() async {
    try {
      final data = await widget.channel.invokeMapMethod<String, dynamic>(
        'callPreview',
        {'deviceId': widget.deviceId},
      );
      if (!mounted) return;
      setState(() {
        report = data;
        loading = false;
      });
      if (data != null) {
        expiry = Timer(
          Duration(milliseconds: data['remainingMs'] as int),
          close,
        );
      }
    } on PlatformException {
      if (mounted) setState(() => loading = false);
    }
  }

  void close() {
    if (!mounted) return;
    setState(() => report = null);
    if (ModalRoute.of(context)?.isCurrent == true) Navigator.pop(context);
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.paused ||
        state == AppLifecycleState.hidden) {
      close();
    }
  }

  @override
  void dispose() {
    expiry?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  String seconds(num ms) => '${(ms / 1000).toStringAsFixed(1)} s';

  String time(dynamic value) {
    final date = value is int
        ? DateTime.fromMillisecondsSinceEpoch(value)
        : DateTime.parse(value as String).toLocal();
    return date.toString().substring(11, 19);
  }

  @override
  Widget build(BuildContext context) {
    final data = report;
    final transcript = data?['transcript'] as String? ?? '';
    final speakers = RegExp(
      r'^Speaker (\d+):',
      multiLine: true,
    ).allMatches(transcript).map((m) => m[1]).toSet();
    final heading = Theme.of(context).textTheme.titleSmall;
    return AlertDialog(
      scrollable: true,
      title: const Text('Developer call diagnostics'),
      content: data == null
          ? Text(
              loading
                  ? 'Checking…'
                  : 'No recent preview. Open after a new one-tap check. Previews expire after 15 minutes or when the app process closes.',
            )
          : Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(data['result'] as String, style: heading),
                if (data['summary'] != null) Text(data['summary'] as String),
                const Divider(),
                Text(
                  '${data["source"]} · ${(data["durationMs"] / 1000).toStringAsFixed(1)} s captured',
                  style: heading,
                ),
                Text(data['muteStatus'] as String),
                if (data['mutedMs'] != null) ...[
                  Text('Estimated muted time · ${seconds(data["mutedMs"])}'),
                  if (data['unknownMs'] > 0)
                    Text(
                      'Mute status unavailable · ${seconds(data["unknownMs"])}',
                    ),
                  Text('Sound above threshold · ${seconds(data["soundMs"])}'),
                  const Text(
                    'Sound can include noise. A recording can miss either voice.',
                  ),
                ],
                if (data['submitted'] == null) const Text('No upload started'),
                if (data['httpStatus'] == 422)
                  const Text('No usable text returned for scoring (HTTP 422).'),
                if (transcript.isEmpty || (data['mutedMs'] ?? 0) > 0) ...[
                  const SizedBox(height: 8),
                  const Text(
                    'If everyone agrees, choose a saved WAV or M4A under 5.5 MB. Confirm before sending it to Sarvam.',
                  ),
                  OutlinedButton(
                    onPressed: () => Navigator.of(context).pop(true),
                    child: const Text('Review saved recording'),
                  ),
                ],
                const Divider(),
                Text('One clip · No interval scoring', style: heading),
                for (final entry in const {
                  'started': 'Mic started',
                  'stopped': 'Mic stopped',
                  'submitted': 'Upload started',
                  'transcriptionStarted': 'Sarvam requested',
                  'scoringStarted': 'AI score requested',
                  'scoringFinished': 'Score returned',
                }.entries)
                  if (data[entry.key] != null)
                    Text('${time(data[entry.key])} · ${entry.value}'),
                if (data['trigger'] != null)
                  Text('Stop reason · ${data["trigger"]}'),
                const Divider(),
                Text('English transcript', style: heading),
                if (transcript.isEmpty)
                  const Text('No transcript returned to this device.')
                else ...[
                  Text(
                    speakers.isEmpty
                        ? 'No numbered speakers'
                        : 'Distinct speaker labels · ${speakers.length}',
                  ),
                  const Text(
                    'Labels are estimates. Check words from each person.',
                  ),
                  const SizedBox(height: 8),
                  Text(transcript),
                ],
                const Divider(),
                const Text(
                  'Private preview · Cleared after 15 minutes. Clearing this view does not remove a family alert.',
                ),
              ],
            ),
      actions: [
        if (data != null)
          TextButton(
            onPressed: () async {
              await widget.channel.invokeMethod<bool>('clearCallPreview');
              close();
            },
            child: const Text('Clear preview'),
          ),
        TextButton(onPressed: close, child: const Text('Close')),
      ],
    );
  }
}
