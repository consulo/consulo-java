package com.siyeh.igtest.internationalization;

import java.util.Locale;

public class StringToUpperWithoutLocaleInspection {
    public void foo()
    {
        String foo = "foo".toUpperCase();
        String bar = "bar".toUpperCase(Locale.US);
    }
}
