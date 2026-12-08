package com.siyeh.igtest.bugs;

public class ReplaceAllDotInspection {
    public void foo()
    {
        String replace = "foo.bar.baz".replaceAll(".", "/");
        String DOT = ".";
        String replace2 = "foo.bar.baz".replaceAll(DOT, "/");
        String replace3 = "foo.bar.baz".replaceAll(",", "/");
    }
}
