package com.siyeh.igtest.internationalization;

public class NumericToStringInspection
{
    public NumericToStringInspection()
    {
    }

    public void foo()
    {
        Integer j = new Integer(0);
        j.toString();
        Short k = new Short((short) 0);
        k.toString();
        Long m = new Long(0);
        m.toString();
        Double d = new Double(0);
        d.toString();
        Float f = new Float(0);
        f.toString();
        Object g = new Float(0);
        g.toString();
    }
}