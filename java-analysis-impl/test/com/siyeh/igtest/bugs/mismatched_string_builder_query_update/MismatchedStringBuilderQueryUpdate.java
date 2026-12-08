package com.siyeh.igtest.bugs.mismatched_string_builder_query_update;

public class MismatchedStringBuilderQueryUpdate {

  void foo() {
    StringBuilder b = new StringBuilder();
    b.append("");
    System.out.println("" + b + "");

    StringBuilder c = new StringBuilder();
    c.append(' ');
  }

  private static CharSequence getSomething()
  {
    StringBuilder sb = new StringBuilder();
    sb.append("abc");
    return sb.reverse();
  }
}
