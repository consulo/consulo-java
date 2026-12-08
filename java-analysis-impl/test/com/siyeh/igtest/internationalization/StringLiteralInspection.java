package com.siyeh.igtest.internationalization;

public class StringLiteralInspection
{
    public StringLiteralInspection()
    {
    }

    public void foo()
    {
        Exception string6 = new Exception("foo");
        String string1 = "foo" + "bar";
        String string2 = "foo";

        String string3 = bar("foo");
        assert false: "false";
        String string4 = "";
        String string5 = " ";
    }

    private String bar(String s)
    {
        return s;
    }
}