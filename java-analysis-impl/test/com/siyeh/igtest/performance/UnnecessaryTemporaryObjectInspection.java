package com.siyeh.igtest.performance;

import java.io.IOException;

public class UnnecessaryTemporaryObjectInspection
{
    public UnnecessaryTemporaryObjectInspection()
    {
    }

    public void foo() throws IOException
    {
        String s = new Integer(3).toString();
        String s2 = new Double(3).toString();
        String s3 = new Short((short) 3).toString();
        String s4 = new Long(3).toString();
        String s5 = new Float(3).toString();
        String s6 = new Boolean(true).toString();

        int i = new Integer("3").intValue();
        double d = new Double("3").doubleValue();
        short sh = new Short("3").shortValue();
        long lo = new Long("3").longValue();
        float f = new Float("3").floatValue();
        boolean b = new Boolean("3").booleanValue();
    }
}