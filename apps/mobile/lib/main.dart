import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'call_diagnostics.dart';
import 'session.dart';
import 'appearance.dart';
import 'review.dart';
import 'recording_review.dart';

void main() => runApp(const ProviderScope(child: SatarkApp()));

class SatarkApp extends StatelessWidget {
  const SatarkApp({super.key});

  @override
  Widget build(BuildContext context) => MaterialApp(
    title: 'Satark',
    debugShowCheckedModeBanner: false,
    theme: satarkTheme(Brightness.light),
    darkTheme: satarkTheme(Brightness.dark),
    themeMode: ThemeMode.system,
    home: const ChatScreen(),
  );
}

class ChatScreen extends ConsumerStatefulWidget {
  const ChatScreen({super.key});

  @override
  ConsumerState<ChatScreen> createState() => _ChatScreenState();
}

class _ChatScreenState extends ConsumerState<ChatScreen>
    with WidgetsBindingObserver {
  final username = TextEditingController();
  final password = TextEditingController();
  final chat = TextEditingController();
  int section = 0;
  bool signedIn = false;
  bool busy = false;
  String? conversationId;
  String? result;
  String? error;
  String? deviceId;
  String? deviceToken;
  String? deviceMessage;
  static const permissionChannel = MethodChannel(
    'org.satark.mobile/permissions',
  );
  Map<String, bool> permissions = {};
  static const languages = {
    'en': 'English',
    'te': 'తెలుగు · Telugu',
    'hi': 'हिन्दी · Hindi',
    'ta': 'தமிழ் · Tamil',
    'kn': 'ಕನ್ನಡ · Kannada',
  };
  bool spokenWarnings = false;
  bool monitoring = false;
  Map<String, dynamic>? signalSnapshot;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    WidgetsBinding.instance.addPostFrameCallback((_) => checkRecording());
    recordings.setMethodCallHandler((call) async {
      if (call.method == 'incoming') await checkRecording();
    });
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      if (signedIn) refreshPermissions();
      checkRecording();
    }
  }

  @override
  void dispose() {
    recordings.setMethodCallHandler(null);
    WidgetsBinding.instance.removeObserver(this);
    username.dispose();
    password.dispose();
    chat.dispose();
    super.dispose();
  }

  bool reviewingRecording = false;
  Future<void> checkRecording({bool pick = false}) async {
    if (!mounted ||
        reviewingRecording ||
        defaultTargetPlatform != TargetPlatform.android) {
      return;
    }
    reviewingRecording = true;
    try {
      final shield = pick
          ? null
          : await recordings.invokeMapMethod<String, dynamic>('takeShield');
      if (!mounted || (shield == null && !signedIn)) return;
      final choose = pick || shield != null;
      if (!choose && await recordings.invokeMethod<bool>('pending') != true) {
        return;
      }
      if (!mounted || (shield == null && !signedIn)) return;
      if (await recordings.invokeMethod<bool>(choose ? 'pick' : 'claim', {
            'manual': pick,
          }) !=
          true) {
        return;
      }
      if (!mounted || (shield == null && !signedIn)) return;
      await Navigator.of(context).push(
        MaterialPageRoute<void>(
          builder: (_) => RecordingReview(
            deviceId: shield?['deviceId'] ?? deviceId,
            shieldCall: shield?['callId'],
            shareText: shield?['shareTranscript'] == true,
          ),
        ),
      );
      if (mounted && signedIn) {
        WidgetsBinding.instance.addPostFrameCallback((_) => checkRecording());
      }
    } on MissingPluginException {
      return;
    } on PlatformException {
      if (mounted) {
        setState(() => error = 'Unable to open the shared recording.');
      }
    } finally {
      reviewingRecording = false;
    }
  }

  Future<void> submit() async {
    if (busy) return;
    final signingIn = !signedIn;
    if (signingIn
        ? username.text.trim().isEmpty || password.text.isEmpty
        : chat.text.trim().isEmpty) {
      setState(
        () => error = signingIn
            ? 'Enter your username and password.'
            : 'Paste a synthetic conversation first.',
      );
      return;
    }
    setState(() {
      busy = true;
      error = null;
    });
    try {
      final api = ref.read(apiProvider);
      if (signingIn) {
        final account = await api.signIn({
          'username': username.text.trim(),
          'password': password.text,
        });
        if (!mounted) return;
        password.clear();
        if (account['role'] != 'citizen') {
          ref.invalidate(apiProvider);
          error = 'Use a citizen account to analyse a conversation.';
        } else {
          signedIn = true;
          if (defaultTargetPlatform == TargetPlatform.android) {
            deviceId = await permissionChannel.invokeMethod<String>(
              'restorePairing',
              {'owner': username.text.trim(), 'origin': api.base},
            );
          }
          await refreshPermissions();
          if (mounted && permissions['offerSetup'] == true) await setupAccess();
          if (mounted) {
            WidgetsBinding.instance.addPostFrameCallback(
              (_) => checkRecording(),
            );
          }
        }
      } else {
        conversationId ??=
            (await api.importChat({
                  'kind': 'text',
                  'content': chat.text.trim(),
                }))['id']
                as String;
        final analysis = await api.analyze(conversationId!);
        result = 'Risk score ${analysis['score']}/100';
      }
    } on LoginRejected {
      error = 'Core rejected these credentials (HTTP 401).';
    } on ServerUnavailable catch (failure) {
      error = 'The server returned HTTP ${failure.statusCode}.';
    } on SocketException {
      error =
          'Cannot reach the server. Check the app server address and Wi-Fi.';
    } on http.ClientException catch (failure) {
      error = 'HTTP client could not connect: ${failure.message}';
    } on HttpException {
      error = 'The connection closed before the server replied.';
    } on SessionExpired {
      await signOut();
      error = 'Your session expired. Sign in again.';
    } catch (_) {
      error = signingIn
          ? 'Sign-in request failed. Check the server address and retry.'
          : 'Analysis failed. Check the connection and try again.';
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> refreshSignalSnapshot() async {
    try {
      final snapshot = await permissionChannel.invokeMapMethod<String, dynamic>(
        'debugSnapshot',
      );
      if (mounted && snapshot != null) {
        setState(() => signalSnapshot = snapshot);
      }
    } on MissingPluginException {
      return;
    } on PlatformException {
      if (mounted) {
        setState(() => error = 'Could not read local signal summary.');
      }
    }
  }

  Future<void> refreshPermissions() async {
    try {
      final status = await permissionChannel.invokeMapMethod<String, bool>(
        'permissionStatus',
      );
      if (mounted && status != null) {
        setState(() {
          permissions = status;
          monitoring = status['monitoring'] ?? false;
          spokenWarnings = status['spokenWarnings'] ?? false;
        });
      }
    } on MissingPluginException {
      return;
    } on PlatformException {
      if (mounted) {
        setState(() => error = 'Could not read Android permission status.');
      }
    }
  }

  Future<void> setupAccess() async {
    final start = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Set up Android access'),
        scrollable: true,
        content: const Text(
          'Android will ask for notifications, contacts to identify unsaved numbers, phone state and microphone access for call tools. '
          'Then choose Satark on each settings screen for notification previews, app usage, floating warnings and caller ID. Return after each choice.\n\n'
          'You can decline any step. Monitoring, AI review and screen sharing still need your consent.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Later'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Set up access'),
          ),
        ],
      ),
    );
    if (mounted) {
      await requestPermission(start == true ? 'setupAccess' : 'skipSetup');
    }
  }

  Future<void> requestPermission(String method) async {
    try {
      await permissionChannel.invokeMethod<bool>(method);
      await Future<void>.delayed(const Duration(milliseconds: 500));
      await refreshPermissions();
    } on MissingPluginException {
      return;
    } on PlatformException {
      if (mounted) {
        setState(
          () => error = 'Android could not open that permission setting.',
        );
      }
    }
  }

  Future<void> pairPhone() async {
    if (busy) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      final api = ref.read(apiProvider);
      final paired = await api.pairMobileDevice({'label': 'Android phone'});
      await permissionChannel.invokeMethod<bool>('storeDeviceCredential', {
        'origin': api.base,
        'owner': username.text.trim(),
        'id': paired['id'],
        'token': paired['token'],
      });
      if (!mounted) return;
      setState(() {
        deviceId = paired['id'] as String;
        deviceToken = paired['token'] as String;
        deviceMessage =
            'Phone paired. Your one-time device token is under Settings → Device pairing.';
      });
    } catch (_) {
      if (mounted) {
        setState(
          () => error = 'Could not pair this phone. Check the connection.',
        );
      }
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> changeRecordingFolder({bool forget = false}) async {
    if (reviewingRecording) return;
    try {
      await recordings.invokeMethod<bool>(
        forget ? 'forgetFolder' : 'configureFolder',
      );
      await refreshPermissions();
    } on PlatformException {
      if (mounted) {
        setState(() => error = 'Could not update the recording folder.');
      }
    }
  }

  Future<void> configureShield(String key, bool value) async {
    try {
      await permissionChannel.invokeMethod<bool>(key, {'enabled': value});
      await refreshPermissions();
      if (key == 'shield' && value && mounted) {
        if (permissions['phoneState'] != true) {
          await requestPermission('phonePermission');
        }
        if (mounted && permissions['overlay'] != true) {
          await requestPermission('overlaySettings');
        }
      }
    } on PlatformException {
      if (mounted) {
        setState(() => error = 'Unable to change the post-call shield.');
      }
    }
  }

  Future<void> configureCallChecks(bool enabled) async {
    if (busy) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      if (enabled) {
        for (final method in [
          'requestMic',
          'phonePermission',
          'requestNotificationPermission',
        ]) {
          final granted = await permissionChannel.invokeMethod<bool>(method);
          if (granted != true) {
            if (mounted) {
              setState(
                () => error =
                    'Call checks require Android 12+, microphone, phone and notification access.',
              );
            }
            return;
          }
        }
      }
      await permissionChannel.invokeMethod<bool>('callChecks', {
        'enabled': enabled,
      });
      await refreshPermissions();
    } on PlatformException {
      if (mounted) {
        setState(() => error = 'Could not configure automatic call checks.');
      }
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> toggleMonitoring() async {
    if (busy) return;
    setState(() {
      busy = true;
      error = null;
    });
    final starting = !monitoring;
    try {
      if (starting) {
        final granted = await permissionChannel.invokeMethod<bool>(
          'requestNotificationPermission',
        );
        if (granted != true) {
          if (mounted) {
            setState(
              () => error =
                  'Allow notifications to receive warnings and manage monitoring.',
            );
          }
          return;
        }
        if (permissions['contacts'] == false) {
          await permissionChannel.invokeMethod<bool>('requestContacts');
        }
        await refreshPermissions();
        if (!mounted) return;
        if (permissions['usageAccess'] != true &&
            permissions['notificationAccess'] != true) {
          final setting = await showModalBottomSheet<String>(
            context: context,
            isScrollControlled: true,
            showDragHandle: true,
            useSafeArea: true,
            builder: (sheet) => SingleChildScrollView(
              padding: const EdgeInsets.fromLTRB(24, 0, 24, 32),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                spacing: 12,
                children: [
                  Text(
                    'Choose what to monitor',
                    style: Theme.of(sheet).textTheme.headlineSmall,
                  ),
                  const Text(
                    'Android needs at least one of these permissions. Enable Satark in Settings, then return and tap Start background monitoring. You can still check chats manually.',
                  ),
                  FilledButton.icon(
                    icon: const Icon(Icons.notifications_outlined),
                    label: const Text('Message notifications'),
                    onPressed: () =>
                        Navigator.pop(sheet, 'openNotificationSettings'),
                  ),
                  OutlinedButton.icon(
                    icon: const Icon(Icons.apps_rounded),
                    label: const Text('Payment and support app usage'),
                    onPressed: () => Navigator.pop(sheet, 'openUsageSettings'),
                  ),
                  TextButton(
                    onPressed: () => Navigator.pop(sheet),
                    child: const Text('Not now'),
                  ),
                ],
              ),
            ),
          );
          if (setting != null && mounted) await requestPermission(setting);
          return;
        }
        await permissionChannel.invokeMethod<bool>('startMonitoring');
      } else {
        await permissionChannel.invokeMethod<bool>('stopMonitoring');
      }
      if (mounted) setState(() => monitoring = starting);
    } on PlatformException catch (failure) {
      if (mounted) {
        setState(
          () => error = failure.message ?? 'Could not change monitoring state.',
        );
      }
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> sendTestSignal() async {
    final token = deviceToken;
    if (token == null || busy) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      await submitTestSignal(ref.read(apiProvider), token);
      if (mounted) {
        setState(
          () => deviceMessage = 'Synthetic test signal accepted by core.',
        );
      }
    } on ServerUnavailable catch (failure) {
      if (mounted) {
        setState(
          () => error =
              'Core rejected signal with HTTP ${failure.statusCode}. Pair this phone again.',
        );
      }
    } catch (_) {
      if (mounted) {
        setState(
          () => error =
              'Signal delivery failed. Check the connection or pair again.',
        );
      }
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> signOut() async {
    if (defaultTargetPlatform == TargetPlatform.android) {
      await permissionChannel.invokeMethod<bool>('forgetPairing');
    }
    if (!mounted) return;
    ref.invalidate(apiProvider); // Drop the in-memory session and transport.
    setState(() {
      section = 0;
      signedIn = false;
      conversationId = result = error = deviceId = deviceToken = deviceMessage =
          null;
      monitoring = spokenWarnings = false;
      signalSnapshot = null;
      chat.clear();
      username.clear();
    });
  }

  Widget permissionRow(String title, String key, String button, String method) {
    final granted = permissions[key] ?? false;
    return ListTile(
      contentPadding: EdgeInsets.zero,
      leading: Icon(
        granted ? Icons.check_circle_rounded : Icons.radio_button_unchecked,
        color: granted ? Theme.of(context).colorScheme.primary : null,
      ),
      title: Text(title),
      subtitle: Text(granted ? 'Allowed' : button),
      onTap: busy || (granted && (key == 'contacts' || key == 'phoneState'))
          ? null
          : () => requestPermission(method),
      trailing: granted && (key == 'contacts' || key == 'phoneState')
          ? null
          : const Icon(Icons.chevron_right),
    );
  }

  @override
  Widget build(BuildContext context) {
    final android = signedIn && defaultTargetPlatform == TargetPlatform.android;
    final theme = Theme.of(context);
    final heading = section == 1
        ? 'Protection'
        : section == 2
        ? 'Settings'
        : 'Satark';
    return Scaffold(
      appBar: AppBar(
        title: Row(
          children: [
            SatarkMark(color: theme.colorScheme.primary),
            const SizedBox(width: 8),
            Flexible(
              child: FittedBox(fit: BoxFit.scaleDown, child: Text(heading)),
            ),
          ],
        ),
        actions: [
          if (signedIn)
            TextButton(
              onPressed: busy ? null : signOut,
              child: const Text('Sign out'),
            ),
        ],
      ),
      bottomNavigationBar: android
          ? NavigationBar(
              selectedIndex: section,
              onDestinationSelected: (index) {
                FocusScope.of(context).unfocus();
                setState(() => section = index);
              },
              destinations: const [
                NavigationDestination(
                  icon: Icon(Icons.home_outlined),
                  selectedIcon: Icon(Icons.home_rounded),
                  label: 'Home',
                ),
                NavigationDestination(
                  icon: SatarkMark(size: 24),
                  label: 'Protection',
                ),
                NavigationDestination(
                  icon: Icon(Icons.tune),
                  label: 'Settings',
                ),
              ],
            )
          : null,
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: BoxConstraints(maxWidth: signedIn ? 700 : 480),
            child: ListView(
              key: ValueKey((signedIn, section)),
              padding: const EdgeInsets.fromLTRB(16, 10, 16, 30),
              keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
              children: [
                if (error != null)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 12),
                    child: Text(
                      error!,
                      style: TextStyle(color: theme.colorScheme.error),
                    ),
                  ),
                if (!signedIn) ...[
                  const ShieldStatus(
                    'Check before you act',
                    'Review a suspicious message or call. Get a second opinion from people you trust.',
                  ),
                  ShieldPanel('Citizen sign-in', Icons.person_outline, [
                    TextField(
                      controller: username,
                      enabled: !busy,
                      autocorrect: false,
                      decoration: const InputDecoration(
                        prefixIcon: Icon(Icons.person_outline),
                        labelText: 'Username',
                      ),
                    ),
                    TextField(
                      controller: password,
                      enabled: !busy,
                      obscureText: true,
                      onSubmitted: (_) => submit(),
                      decoration: const InputDecoration(
                        prefixIcon: Icon(Icons.lock_outline),
                        labelText: 'Password',
                      ),
                    ),

                    FilledButton(
                      onPressed: busy ? null : submit,
                      child: Text(busy ? 'Please wait…' : 'Sign in'),
                    ),
                  ]),
                ] else if (section == 0) ...[
                  if (android)
                    ShieldStatus(
                      deviceId == null
                          ? 'Set up protection'
                          : monitoring
                          ? 'Monitoring is on'
                          : 'Monitoring is off',
                      deviceId == null
                          ? 'Pair your phone to get warnings about suspicious messages and calls.'
                          : monitoring
                          ? 'Satark checks permitted activity. Review access in Settings.'
                          : 'Allow notifications and contacts to check messages from unsaved numbers.',
                      enabled: monitoring,
                      action: FilledButton(
                        onPressed: busy
                            ? null
                            : deviceId == null
                            ? pairPhone
                            : toggleMonitoring,
                        child: Text(
                          deviceId == null
                              ? 'Pair this phone to enable monitoring'
                              : monitoring
                              ? 'Stop background monitoring'
                              : 'Start background monitoring',
                        ),
                      ),
                    ),
                  if (deviceMessage != null)
                    Padding(
                      padding: const EdgeInsets.only(bottom: 12),
                      child: Text(deviceMessage!),
                    ),
                  if (android)
                    ShieldPanel('Quick checks', Icons.bolt_rounded, [
                      if (kDebugMode)
                        OutlinedButton.icon(
                          icon: const Icon(Icons.document_scanner_outlined),
                          label: const Text('Live Chat Shield · WhatsApp'),
                          onPressed: busy
                              ? null
                              : () async {
                                  try {
                                    await permissionChannel.invokeMethod<bool>(
                                      'chatProbe',
                                    );
                                  } on PlatformException catch (failure) {
                                    if (context.mounted) {
                                      ScaffoldMessenger.of(
                                        context,
                                      ).showSnackBar(
                                        SnackBar(
                                          content: Text(
                                            failure.message ??
                                                'Screen test unavailable.',
                                          ),
                                        ),
                                      );
                                    }
                                  }
                                },
                        ),
                      OutlinedButton.icon(
                        icon: const Icon(Icons.audio_file_outlined),
                        onPressed: busy
                            ? null
                            : () => checkRecording(pick: true),
                        label: const Text('Review a saved call · up to 1 hour'),
                      ),
                    ]),
                  ShieldPanel('Analyse a conversation', Icons.forum_outlined, [
                    const Text(
                      'Paste synthetic messages, one per line. Use You: for your replies.',
                    ),
                    TextField(
                      controller: chat,
                      enabled: !busy,
                      minLines: 3,
                      maxLines: 10,
                      maxLength: 64000,
                      decoration: const InputDecoration(
                        labelText: 'Synthetic conversation',
                      ),
                      onChanged: (_) => setState(() {
                        conversationId = result = error = null;
                      }),
                    ),

                    FilledButton(
                      onPressed: busy ? null : submit,
                      child: Text(busy ? 'Please wait…' : 'Analyse chat'),
                    ),
                    if (result != null)
                      Semantics(
                        liveRegion: true,
                        child: Text(
                          result!,
                          style: Theme.of(context).textTheme.titleLarge,
                        ),
                      ),

                    if (android)
                      OutlinedButton(
                        onPressed: busy
                            ? null
                            : () => Navigator.of(context).push(
                                MaterialPageRoute<void>(
                                  builder: (_) => ConversationReview(
                                    initialText: chat.text,
                                    deviceId: deviceId,
                                  ),
                                ),
                              ),
                        child: const Text('AI conversation review'),
                      ),
                  ]),
                ] else if (section == 1) ...[
                  ShieldPanel('Messages', Icons.chat_bubble_outline, [
                    SwitchListTile(
                      contentPadding: EdgeInsets.zero,
                      title: const Text('AI scoring for notifications'),
                      subtitle: const Text(
                        'AI checks up to 20 filtered previews and replies per unsaved number over 30 minutes. Two incoming messages normally trigger review. A sensitive SMS or opening a requested app can trigger it sooner. Private details may remain. High-risk summaries go to active family contacts. Turn off for local phrase matching.',
                      ),
                      value: permissions['cloudReview'] ?? false,
                      onChanged: busy || monitoring
                          ? null
                          : (value) async {
                              await permissionChannel.invokeMethod<bool>(
                                'cloudReview',
                                {'enabled': value},
                              );
                              await refreshPermissions();
                            },
                    ),
                    if (monitoring)
                      const Text('Stop monitoring to change AI scoring.'),
                    if (kDebugMode && permissions['chatSupported'] == true)
                      SwitchListTile(
                        contentPadding: EdgeInsets.zero,
                        title: const Text('WhatsApp chat shortcut'),
                        subtitle: const Text(
                          'Offer Check chat for 30 seconds after opening WhatsApp following an unsaved message. Requires AI scoring, monitoring and usage access. Screen sharing always requires your approval.',
                        ),
                        value: permissions['chatShortcut'] == true,
                        onChanged: busy || deviceId == null
                            ? null
                            : (value) async {
                                await permissionChannel.invokeMethod<bool>(
                                  'chatShortcut',
                                  {'enabled': value},
                                );
                                await refreshPermissions();
                                if (mounted &&
                                    value &&
                                    permissions['overlay'] != true) {
                                  await requestPermission('overlaySettings');
                                }
                              },
                      ),
                  ]),
                  ShieldPanel('Calls', Icons.phone_outlined, [
                    SwitchListTile(
                      title: const Text('One-tap call checks'),
                      contentPadding: EdgeInsets.zero,
                      subtitle: const Text(
                        'After everyone agrees, tap “Tap to record & check this call” within 90 seconds. Ignoring it leaves the microphone off. Record up to 150 seconds. Sarvam translates and Gemini scores automatically. At 60/100 or above, active family contacts receive the AI summary and transcript.',
                      ),
                      value: permissions['callChecks'] ?? false,
                      onChanged: busy || deviceId == null
                          ? null
                          : configureCallChecks,
                    ),
                    if (permissions['callChecks'] == true) ...[
                      if (permissions['callScreening'] != true) ...[
                        const Text(
                          'Cellular call prompts are off. Choose Satark as the caller ID and spam app. This replaces your current screening app and leaves your phone dialer unchanged.',
                        ),
                        OutlinedButton(
                          onPressed: busy
                              ? null
                              : () => requestPermission(
                                  'requestCallScreeningRole',
                                ),
                          child: const Text('Set up cellular calls'),
                        ),
                      ] else
                        const Text(
                          'Satark is the cellular call screening app.',
                        ),
                      if (permissions['contacts'] != true)
                        const Text(
                          'Allow saved contact lookup to identify unsaved callers.',
                        ),
                      if (!monitoring)
                        const Text('Start monitoring to receive call prompts.'),
                    ],
                    if (permissions['phoneStateSupported'] == true) ...[
                      SwitchListTile(
                        contentPadding: EdgeInsets.zero,
                        title: const Text('Post-call shield'),
                        subtitle: const Text(
                          'Show a floating shield for two minutes after an answered cellular call from an unsaved number. Tap it and choose that call’s recording only with everyone’s consent. Selection immediately sends audio to Sarvam and the English transcript to Gemini. At 60/100 or higher, linked family receives the summary.',
                        ),
                        value: permissions['shield'] == true,
                        onChanged: busy || deviceId == null
                            ? null
                            : (v) => configureShield('shield', v),
                      ),
                      if (permissions['shield'] == true) ...[
                        ListTile(
                          contentPadding: EdgeInsets.zero,
                          leading: const Icon(Icons.folder_open),
                          title: Text(
                            permissions['recordingFolder'] == true
                                ? 'Change recording folder'
                                : 'Choose recording folder',
                          ),
                          subtitle: const Text(
                            'Satark remembers read access to this folder. Private Google Phone recordings can be shared from call history. Drag the shield to × to dismiss.',
                          ),
                          onTap: busy ? null : () => changeRecordingFolder(),
                          trailing: permissions['recordingFolder'] == true
                              ? IconButton(
                                  tooltip: 'Forget recording folder',
                                  icon: const Icon(Icons.folder_off_outlined),
                                  onPressed: busy
                                      ? null
                                      : () =>
                                            changeRecordingFolder(forget: true),
                                )
                              : const Icon(Icons.chevron_right),
                        ),
                        CheckboxListTile(
                          contentPadding: EdgeInsets.zero,
                          title: const Text(
                            'Also share the English transcript with family at high risk',
                          ),
                          value: permissions['shieldText'] == true,
                          onChanged: busy
                              ? null
                              : (v) => configureShield('shieldText', v == true),
                        ),
                        permissionRow(
                          'Display over other apps',
                          'overlay',
                          'Set up',
                          'overlaySettings',
                        ),
                        const Text(
                          'Requires monitoring, saved contact lookup, phone state and the caller ID role in Settings. Use a recording saved to accessible storage.',
                        ),
                      ],
                    ],
                  ]),
                ] else ...[
                  ShieldPanel('Warnings', Icons.notifications_none, [
                    DropdownButtonFormField<String>(
                      isExpanded: true,
                      key: ValueKey(
                        languages.keys
                            .where((k) => permissions['language_$k'] == true)
                            .join(),
                      ),
                      decoration: const InputDecoration(
                        labelText: 'Warning language',
                        border: OutlineInputBorder(),
                      ),
                      initialValue: languages.keys.firstWhere(
                        (k) => permissions['language_$k'] == true,
                        orElse: () => 'en',
                      ),
                      items: [
                        for (final item in languages.entries)
                          DropdownMenuItem(
                            value: item.key,
                            child: Text(item.value),
                          ),
                      ],
                      onChanged: (code) async {
                        if (code == null) return;
                        await permissionChannel.invokeMethod<bool>(
                          'warningLanguage',
                          {'code': code},
                        );
                        await refreshPermissions();
                      },
                    ),
                    const Text(
                      'Applies to warnings and voice on this phone. Tap a risk notification to give feedback or ask linked family to call.',
                    ),
                    SwitchListTile(
                      contentPadding: EdgeInsets.zero,
                      title: const Text('Payment warning banner'),
                      subtitle: const Text(
                        'Show a brief warning over apps when payment activity coincides with high risk. Tap to dismiss. Android can hide banners on protected screens.',
                      ),
                      value: permissions['paymentBanner'] == true,
                      onChanged: busy || deviceId == null
                          ? null
                          : (value) async {
                              await permissionChannel.invokeMethod<bool>(
                                'paymentBanner',
                                {'enabled': value},
                              );
                              await refreshPermissions();
                              if (mounted &&
                                  value &&
                                  permissions['overlay'] != true) {
                                await requestPermission('overlaySettings');
                              }
                            },
                    ),
                    if (permissions['paymentBanner'] == true &&
                        permissions['overlay'] != true &&
                        permissions['shield'] != true)
                      permissionRow(
                        'Display over other apps',
                        'overlay',
                        'Set up',
                        'overlaySettings',
                      ),
                    SwitchListTile(
                      contentPadding: EdgeInsets.zero,
                      title: const Text('Spoken warnings'),
                      subtitle: const Text(
                        'Speak cautions and risk warnings. English is used if the selected voice is unavailable.',
                      ),
                      value: spokenWarnings,
                      onChanged: (value) async {
                        setState(() => spokenWarnings = value);
                        await permissionChannel.invokeMethod<bool>(
                          'setSpokenWarnings',
                          {'enabled': value},
                        );
                      },
                    ),
                  ]),
                  ShieldPanel(
                    'Android access',
                    Icons.admin_panel_settings_outlined,
                    [
                      OutlinedButton(
                        onPressed: setupAccess,
                        child: const Text('Set up missing permissions'),
                      ),
                      const Text(
                        'Check unsaved SMS, WhatsApp and Telegram previews for links, sensitive requests and remote access. Opening an app requested by an unsaved sender within five minutes can warn you and linked family, even with AI off. AI can use a verification notice after a sensitive request. Its code stays private.',
                      ),
                      permissionRow(
                        'Saved contact lookup',
                        'contacts',
                        'Allow',
                        'requestContacts',
                      ),
                      permissionRow(
                        'App usage access',
                        'usageAccess',
                        'Open settings',
                        'openUsageSettings',
                      ),
                      permissionRow(
                        'Notification access',
                        'notificationAccess',
                        'Open settings',
                        'openNotificationSettings',
                      ),
                      if (permissions['phoneStateSupported'] == true &&
                          (permissions['cloudReview'] == true ||
                              permissions['shield'] == true))
                        permissionRow(
                          'Cellular call duration (no microphone)',
                          'phoneState',
                          'Allow',
                          'phonePermission',
                        ),
                      permissionRow(
                        'Caller ID and spam app (required for cellular calls)',
                        'callScreening',
                        'Set up',
                        'requestCallScreeningRole',
                      ),
                    ],
                  ),
                  ShieldPanel('Device pairing', Icons.phonelink_lock_outlined, [
                    const Text(
                      'Pair this phone first. Start monitoring on Home. Call signals require making Satark your default screening app.',
                    ),
                    const SizedBox(height: 8),
                    OutlinedButton(
                      onPressed: busy || deviceId != null ? null : pairPhone,
                      child: Text(
                        deviceId == null ? 'Pair this phone' : 'Phone paired',
                      ),
                    ),
                    if (deviceId != null && deviceToken != null) ...[
                      SelectableText('Device ID: $deviceId'),
                      SelectableText('Device token: $deviceToken'),
                      FilledButton.tonal(
                        onPressed: busy ? null : sendTestSignal,
                        child: const Text('Send synthetic test signal'),
                      ),
                    ],
                    if (deviceMessage != null) Text(deviceMessage!),
                  ]),
                  if (kDebugMode)
                    ShieldPanel('Diagnostics', Icons.troubleshoot, [
                      if (kDebugMode && deviceId != null)
                        OutlinedButton.icon(
                          icon: const Icon(Icons.lock_outline),
                          onPressed: () async {
                            final chooseFile = await showDialog<bool>(
                              context: context,
                              builder: (_) => CallDiagnosticsDialog(
                                deviceId: deviceId!,
                                channel: permissionChannel,
                              ),
                            );
                            if (chooseFile == true &&
                                context.mounted &&
                                signedIn) {
                              await Navigator.of(context).push(
                                MaterialPageRoute<void>(
                                  builder: (_) => ConversationReview(
                                    initialText: '',
                                    deviceId: deviceId,
                                    chooseRecording: true,
                                  ),
                                ),
                              );
                            }
                          },
                          label: const Text('Developer call diagnostics'),
                        ),
                      OutlinedButton(
                        onPressed: refreshSignalSnapshot,
                        child: const Text('Review locally observed signals'),
                      ),
                      if (signalSnapshot != null) ...[
                        Text(
                          "Last call check: ${signalSnapshot!['lastCallCheck'] ?? 'None yet'}",
                        ),
                        Text(
                          "Last message or call preview: ${signalSnapshot!['preview'] ?? 'None observed'}",
                        ),
                        Text(
                          'Last background delivery: ${signalSnapshot!['delivery'] ?? 'None recorded'}',
                        ),
                        Text(
                          'Foreground apps observed in the last 24 hours: ${(signalSnapshot!['recentForegroundPackages'] as List?)?.join(', ') ?? ''}',
                        ),
                        const Text('App usage duration in the last 24 hours:'),
                        ...((signalSnapshot!['appUsageDurations'] as List?) ??
                                const [])
                            .map((usage) {
                              final item = Map<String, dynamic>.from(
                                usage as Map,
                              );
                              final minutes =
                                  ((item['durationMs'] as num? ?? 0) / 60000)
                                      .round();
                              return Text(
                                '${item['packageName']}: $minutes min',
                              );
                            }),
                        Text(
                          'Notification count observed by Satark: ${signalSnapshot!['notificationCount'] ?? 0}',
                        ),
                        Text(
                          'Last notification app package: ${signalSnapshot!['lastNotificationPackage'] ?? 'none'}',
                        ),
                        const Text(
                          'With AI scoring enabled, filtered previews are sent for cloud review. Otherwise core receives cue labels and a sender reference.',
                        ),
                      ],
                    ]),
                ],
              ],
            ),
          ),
        ),
      ),
    );
  }
}
