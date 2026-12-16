import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';

void main() => runApp(Directionality(
  textDirection: TextDirection.ltr,
  child: ColoredBox(
    color: const Color(0xff18252f),
    child: Center(child: GestureDetector(
      onTap: () => const MethodChannel('com.dshtermux/workspace').invokeMethod<void>('openWorkspace'),
      child: const Padding(padding: EdgeInsets.all(24), child: Text('Open native workspace',
        style: TextStyle(color: Color(0xffffffff), fontSize: 24))),
    )),
  ),
));
