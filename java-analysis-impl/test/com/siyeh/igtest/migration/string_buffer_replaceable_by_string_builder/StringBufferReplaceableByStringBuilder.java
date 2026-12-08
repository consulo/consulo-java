package com.siyeh.igtest.migration.string_buffer_replaceable_by_string_builder;

public class StringBufferReplaceableByStringBuilder {

    public void foo()
    {
        StringBuffer buffer = new StringBuffer();
        buffer.append("bar");
        buffer.append("bar");
        System.out.println(buffer.toString());
    }

    public StringBuffer foo2()
    {
        StringBuffer buffer = new StringBuffer();
        buffer.append("bar");
        buffer.append("bar");
        System.out.println(buffer.toString());
        return buffer;
    }

    StringBuffer bar() {
        StringBuffer stringBuffer = new StringBuffer();
        return stringBuffer.append("asdf");
    }

    void argument(StringBuffer buffer) {}
    void caller() {
        StringBuffer sb = new StringBuffer();
        argument(sb.append("asdf").append("wait"));
    }
}
