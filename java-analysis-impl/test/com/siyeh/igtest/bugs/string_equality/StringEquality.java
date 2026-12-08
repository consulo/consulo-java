package com.siyeh.igtest.bugs.string_equality;

public class StringEquality {

  void foo(String s, String t) {
    boolean a = s == null;
    boolean b = t == s;
    boolean c = t ==
  }
}
