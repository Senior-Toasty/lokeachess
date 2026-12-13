import 'app/bootstrap.dart';
import 'app/environment.dart';

Future<void> main() async {
  await bootstrapApp(AppEnvironment.fromDartDefines());
}
