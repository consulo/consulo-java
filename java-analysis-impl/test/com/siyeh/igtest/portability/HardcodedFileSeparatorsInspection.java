package com.siyeh.igtest.portability;

public class HardcodedFileSeparatorsInspection
{
    public HardcodedFileSeparatorsInspection()
    {
    }

    public static void foo()
    {
        String backSlash = "\\";
        String slash           = "/";
        String date           = "dd/MM/yy";
        String date2           = "sdd/MM/yy";
        String tag1           = "<foo/>";
        String tag2           = "</foo>";
        String url            = "jdbc:hsqldb:hsql://localhost:9013";
    }
}