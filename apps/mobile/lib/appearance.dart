import 'package:flutter/material.dart';

class SatarkMark extends StatelessWidget {
  const SatarkMark({super.key, this.size = 26, this.color});
  final double size;
  final Color? color;

  @override
  Widget build(BuildContext context) => Image.asset(
    'assets/satark.png',
    width: size,
    height: size,
    excludeFromSemantics: true,
    color:
        color ??
        IconTheme.of(context).color ??
        Theme.of(context).colorScheme.primary,
    filterQuality: FilterQuality.medium,
  );
}

ThemeData satarkTheme(Brightness brightness) {
  final dark = brightness == Brightness.dark;
  final colors =
      ColorScheme.fromSeed(
        seedColor: const Color(0xff007568),
        brightness: brightness,
      ).copyWith(
        primary: dark ? const Color(0xff7de2ca) : const Color(0xff00695c),
        surface: dark ? const Color(0xff14272f) : const Color(0xfff9fcfc),
        onSurface: dark ? const Color(0xffe6f2f1) : const Color(0xff122d37),
        outlineVariant: dark
            ? const Color(0xff314750)
            : const Color(0xffd7e4e6),
      );
  final canvas = dark ? const Color(0xff0b1a22) : const Color(0xffeaf2f3);
  final shape = RoundedRectangleBorder(borderRadius: BorderRadius.circular(16));
  return ThemeData(
    useMaterial3: true,
    colorScheme: colors,
    scaffoldBackgroundColor: canvas,
    appBarTheme: AppBarTheme(
      backgroundColor: canvas,
      foregroundColor: colors.onSurface,
      centerTitle: false,
      scrolledUnderElevation: 0,
      titleTextStyle: TextStyle(
        fontSize: 21,
        fontWeight: FontWeight.w800,
        letterSpacing: -.6,
        color: colors.onSurface,
      ),
    ),
    navigationBarTheme: NavigationBarThemeData(
      backgroundColor: colors.surface,
      indicatorColor: colors.primaryContainer,
      elevation: 0,
      height: 72,
    ),
    cardTheme: CardThemeData(
      color: colors.surface,
      elevation: 0,
      margin: EdgeInsets.zero,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(22),
        side: BorderSide(color: colors.outlineVariant),
      ),
    ),
    listTileTheme: ListTileThemeData(
      titleTextStyle: TextStyle(
        fontSize: 16,
        fontWeight: FontWeight.w600,
        color: colors.onSurface,
      ),
      subtitleTextStyle: TextStyle(
        fontSize: 14,
        height: 1.42,
        color: colors.onSurfaceVariant,
      ),
    ),
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: canvas,
      contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 16),
      border: OutlineInputBorder(borderRadius: BorderRadius.circular(14)),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(14),
        borderSide: BorderSide(color: colors.outlineVariant),
      ),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        shape: shape,
        minimumSize: const Size(0, 50),
        textStyle: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700),
      ),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        shape: shape,
        minimumSize: const Size(0, 50),
        side: BorderSide(color: colors.outlineVariant),
      ),
    ),
    snackBarTheme: const SnackBarThemeData(behavior: SnackBarBehavior.floating),
  );
}

class ShieldPanel extends StatelessWidget {
  const ShieldPanel(this.title, this.icon, this.children, {super.key});
  final String title;
  final IconData icon;
  final List<Widget> children;
  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.only(bottom: 16),
    child: Card(
      child: Padding(
        padding: const EdgeInsets.all(18),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          spacing: 12,
          children: [
            Row(
              children: [
                Icon(icon, color: Theme.of(context).colorScheme.primary),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(
                    title,
                    style: Theme.of(context).textTheme.titleLarge?.copyWith(
                      fontWeight: FontWeight.w700,
                      letterSpacing: -.5,
                    ),
                  ),
                ),
              ],
            ),
            ...children,
          ],
        ),
      ),
    ),
  );
}

class ShieldStatus extends StatelessWidget {
  const ShieldStatus(
    this.heading,
    this.description, {
    this.action,
    this.enabled = false,
    super.key,
  });
  final String heading, description;
  final Widget? action;
  final bool enabled;
  @override
  Widget build(BuildContext context) => Container(
    margin: const EdgeInsets.only(bottom: 16),
    decoration: BoxDecoration(
      borderRadius: BorderRadius.circular(24),
      gradient: const LinearGradient(
        begin: Alignment.topLeft,
        end: Alignment.bottomRight,
        colors: [Color(0xff112e40), Color(0xff006960)],
      ),
    ),
    child: Stack(
      children: [
        Positioned(
          right: -18,
          top: -22,
          child: const SatarkMark(size: 148, color: Color(0x147bffe4)),
        ),
        Padding(
          padding: const EdgeInsets.all(20),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            spacing: 10,
            children: [
              Row(
                children: [
                  SatarkMark(
                    color: enabled ? const Color(0xff9af4d8) : Colors.white,
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Text(
                      heading,
                      style: const TextStyle(
                        fontSize: 22,
                        fontWeight: FontWeight.w700,
                        color: Colors.white,
                        letterSpacing: -.5,
                      ),
                    ),
                  ),
                ],
              ),
              Text(
                description,
                style: const TextStyle(
                  color: Color(0xffd3ede9),
                  height: 1.45,
                  fontSize: 15,
                ),
              ),
              if (action != null)
                FilledButtonTheme(
                  data: FilledButtonThemeData(
                    style: FilledButton.styleFrom(
                      backgroundColor: const Color(0xffacfade),
                      foregroundColor: const Color(0xff103c38),
                      minimumSize: const Size(0, 48),
                    ),
                  ),
                  child: action!,
                ),
            ],
          ),
        ),
      ],
    ),
  );
}
