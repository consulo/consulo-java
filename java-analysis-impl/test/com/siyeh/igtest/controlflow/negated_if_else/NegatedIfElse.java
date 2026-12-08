package com.siyeh.igtest.controlflow.negated_if_else;

public class NegatedIfElse
{

    public static void main(String[] args)
    {
        boolean foo = baz();
        boolean bar = baz();
        Object bazoom = new Object();
        if(foo != bar)
        {
           System.out.println("");
        }
        else
        {
           System.out.println("");
        }
        if(bazoom != null)
        {
           System.out.println("");
        }
        else
        {
          System.out.println("");
        }
    }

    private static boolean baz()
    {
        return true;
    }

    void foo(int i) {
        if (i != 0) {
        }
    }
}
