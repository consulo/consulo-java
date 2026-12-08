package com.siyeh.igtest.bugs;

public class EqualsBetweenInconvertibleTypesInspection {

    public void foo()
    {
        Integer foo = new Integer(3);
        Double bar = new Double(3);
        foo.equals(bar);
    }
}
