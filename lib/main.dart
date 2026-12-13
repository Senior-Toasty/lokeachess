import 'dart:convert';

import 'package:dartchess/dartchess.dart' hide File;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:shared_preferences/shared_preferences.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final raw = jsonDecode(await rootBundle.loadString('assets/themes/palettes.json')) as List;
  final palettes = raw.map((e) => Palette.fromJson(e as Map<String, dynamic>)).toList();
  final prefs = await SharedPreferences.getInstance();
  final saved = prefs.getString('palette');
  final start = palettes.firstWhere((p) => p.name == saved, orElse: () => palettes.first);
  runApp(LokeaApp(palettes: palettes, start: start, prefs: prefs));
}

Color hex(String s) => Color(int.parse('FF${s.substring(1)}', radix: 16));

class Palette {
  Palette.fromJson(Map<String, dynamic> j)
      : name = j['name'] as String,
        category = j['category'] as String,
        primary = hex(j['primary'] as String),
        accent = hex(j['accent'] as String),
        background = hex(j['background'] as String),
        surface = hex(j['surface'] as String),
        text = hex(j['text'] as String);

  final String name, category;
  final Color primary, accent, background, surface, text;

  Color get onBackground =>
      background.computeLuminance() > 0.35 ? const Color(0xFF111111) : Colors.white;
  Color get light => Color.lerp(surface, Colors.white, 0.55)!;
  Color get dark => Color.lerp(primary, const Color(0xFF808080), 0.2)!;
}

class LokeaApp extends StatefulWidget {
  const LokeaApp({super.key, required this.palettes, required this.start, required this.prefs});

  final List<Palette> palettes;
  final Palette start;
  final SharedPreferences prefs;

  @override
  State<LokeaApp> createState() => _LokeaAppState();
}

class _LokeaAppState extends State<LokeaApp> {
  late Palette palette = widget.start;

  void pick(Palette p) {
    setState(() => palette = p);
    widget.prefs.setString('palette', p.name);
  }

  @override
  Widget build(BuildContext context) {
    final p = palette;
    return MaterialApp(
      title: 'Lokeachess',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        useMaterial3: true,
        colorScheme: ColorScheme.fromSeed(seedColor: p.primary),
        scaffoldBackgroundColor: p.background,
        appBarTheme: AppBarTheme(backgroundColor: p.background, foregroundColor: p.onBackground),
      ),
      home: BoardScreen(palettes: widget.palettes, palette: p, onPick: pick),
    );
  }
}

class BoardScreen extends StatefulWidget {
  const BoardScreen({super.key, required this.palettes, required this.palette, required this.onPick});

  final List<Palette> palettes;
  final Palette palette;
  final ValueChanged<Palette> onPick;

  @override
  State<BoardScreen> createState() => _BoardScreenState();
}

class _BoardScreenState extends State<BoardScreen> {
  final List<Position> history = [Chess.initial];
  Square? selected;

  Position get position => history.last;

  Future<void> tap(Square square) async {
    final from = selected;
    if (from != null) {
      var to = square;
      final dests = position.legalMovesOf(from);
      // Castling: tapping two squares from the king means the rook square.
      if (position.board.pieceAt(from)?.role == Role.king && !dests.has(to) && from % 8 == 4) {
        final rank = from ~/ 8 * 8;
        if (to == rank + 6) to = Square(rank + 7);
        if (to == rank + 2) to = Square(rank);
      }
      if (dests.has(to)) {
        Role? promotion;
        final piece = position.board.pieceAt(from);
        if (piece?.role == Role.pawn && (to ~/ 8 == 0 || to ~/ 8 == 7)) {
          promotion = await askPromotion(piece!.color);
          if (promotion == null || !mounted) return;
        }
        setState(() {
          history.add(position.play(NormalMove(from: from, to: to, promotion: promotion)));
          selected = null;
        });
        return;
      }
    }
    setState(() {
      selected = position.board.pieceAt(square)?.color == position.turn ? square : null;
    });
  }

  Future<Role?> askPromotion(Side side) => showDialog<Role>(
        context: context,
        builder: (context) => SimpleDialog(
          title: const Text('Promote to'),
          children: [
            for (final role in [Role.queen, Role.rook, Role.bishop, Role.knight])
              SimpleDialogOption(
                onPressed: () => Navigator.pop(context, role),
                child: Text(role.name),
              ),
          ],
        ),
      );

  String get status {
    final side = position.turn == Side.white ? 'White' : 'Black';
    if (position.isGameOver) {
      final winner = position.outcome?.winner;
      if (winner == null) return 'Draw';
      return '${winner == Side.white ? 'White' : 'Black'} wins';
    }
    return position.isCheck ? '$side is in check' : '$side to move';
  }

  @override
  Widget build(BuildContext context) {
    final p = widget.palette;
    return Scaffold(
      appBar: AppBar(
        title: const Text('Lokeachess'),
        actions: [
          IconButton(
            icon: const Icon(Icons.palette_outlined),
            onPressed: () => Navigator.push(
              context,
              MaterialPageRoute<void>(
                builder: (_) => ThemeScreen(palettes: widget.palettes, onPick: widget.onPick),
              ),
            ),
          ),
          IconButton(
            icon: const Icon(Icons.undo),
            onPressed: history.length > 1
                ? () => setState(() {
                      history.removeLast();
                      selected = null;
                    })
                : null,
          ),
          IconButton(
            icon: const Icon(Icons.refresh),
            onPressed: () => setState(() {
              history.length = 1;
              selected = null;
            }),
          ),
        ],
      ),
      body: SafeArea(
        child: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Padding(
              padding: const EdgeInsets.all(8),
              child: AspectRatio(
                aspectRatio: 1,
                child: GridView.builder(
                  physics: const NeverScrollableScrollPhysics(),
                  gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(crossAxisCount: 8),
                  itemCount: 64,
                  itemBuilder: (context, i) => cell(Square((7 - i ~/ 8) * 8 + i % 8), p),
                ),
              ),
            ),
            const SizedBox(height: 16),
            Text(status, style: TextStyle(fontSize: 20, color: p.onBackground)),
          ],
        ),
      ),
    );
  }

  Widget cell(Square square, Palette p) {
    final piece = position.board.pieceAt(square);
    final from = selected;
    final target = from != null && position.legalMovesOf(from).has(square);
    var color = (square % 8 + square ~/ 8).isOdd ? p.light : p.dark;
    if (square == from) color = p.accent;
    return GestureDetector(
      onTap: () => tap(square),
      child: LayoutBuilder(
        builder: (context, box) => Container(
          color: color,
          alignment: Alignment.center,
          foregroundDecoration: target
              ? BoxDecoration(border: Border.all(color: p.accent, width: 4))
              : null,
          child: piece == null
              ? null
              : RotatedBox(
                  // Black pieces face the player sitting opposite.
                  quarterTurns: piece.color == Side.black ? 2 : 0,
                  child: Text(
                    glyph(piece.role),
                    textScaler: TextScaler.noScaling,
                    style: TextStyle(
                      fontSize: box.maxWidth * 0.75,
                      height: 1,
                      color: piece.color == Side.white ? Colors.white : Colors.black,
                      shadows: [
                        Shadow(
                          blurRadius: 3,
                          color: piece.color == Side.white ? Colors.black : Colors.white,
                        ),
                      ],
                    ),
                  ),
                ),
        ),
      ),
    );
  }

  String glyph(Role role) => '${switch (role) {
        Role.king => '\u265A',
        Role.queen => '\u265B',
        Role.rook => '\u265C',
        Role.bishop => '\u265D',
        Role.knight => '\u265E',
        Role.pawn => '\u265F',
      }}\uFE0E';
}

class ThemeScreen extends StatelessWidget {
  const ThemeScreen({super.key, required this.palettes, required this.onPick});

  final List<Palette> palettes;
  final ValueChanged<Palette> onPick;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text('${palettes.length} themes')),
      body: ListView.builder(
        itemCount: palettes.length,
        itemBuilder: (context, i) {
          final p = palettes[i];
          return ListTile(
            tileColor: p.background,
            title: Text(p.name, style: TextStyle(color: p.onBackground)),
            subtitle: Text(p.category, style: TextStyle(color: p.onBackground)),
            trailing: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                for (final c in [p.light, p.dark, p.accent])
                  Container(width: 24, height: 24, color: c),
              ],
            ),
            onTap: () {
              onPick(p);
              Navigator.pop(context);
            },
          );
        },
      ),
    );
  }
}
