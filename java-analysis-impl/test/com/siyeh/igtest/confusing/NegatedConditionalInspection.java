package com.siyeh.igtest.confusing;

public class NegatedConditionalInspection
{

    public static void main(String[] args)
    {
        boolean foo = baz();
        boolean bar = baz();
        Object bazoom = new Object();
        boolean out = (foo != bar)?bar:foo;

    }

    private static boolean baz()
    {
        return true;
    }
}
