package com.intellij.java.compiler.impl.javaCompiler;

import consulo.util.xml.serializer.annotation.AbstractCollection;
import consulo.util.xml.serializer.annotation.Attribute;
import consulo.util.xml.serializer.annotation.MapAnnotation;
import consulo.util.xml.serializer.annotation.Property;
import consulo.util.xml.serializer.annotation.Tag;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Persistent state of {@link JavaCompilerConfiguration}.
 *
 * @author VISTALL
 * @since 2026-12-08
 */
public class JavaCompilerConfigurationState {
    @Tag("profile")
    public static class Profile {
        @Attribute("default")
        public boolean isDefault;

        @Attribute("name")
        public String name = "";

        @Attribute("enabled")
        public boolean enabled;

        @Property(surroundWithTag = false)
        public @Nullable SourceOutputDir sourceOutputDir;

        @Property(surroundWithTag = false)
        public @Nullable SourceTestOutputDir sourceTestOutputDir;

        @Property(surroundWithTag = false)
        public @Nullable OutputRelativeToContentRoot outputRelativeToContentRoot;

        @Property(surroundWithTag = false)
        @MapAnnotation(
            surroundWithTag = false,
            entryTagName = "option",
            keyAttributeName = "name",
            valueAttributeName = "value",
            surroundKeyWithTag = false,
            surroundValueWithTag = false,
            sortBeforeSave = false
        )
        public Map<String, String> options = new LinkedHashMap<>();

        @Property(surroundWithTag = false)
        @AbstractCollection(surroundWithTag = false, elementTag = "processor", elementValueAttribute = "name")
        public List<String> processors = new ArrayList<>();

        @Property(surroundWithTag = false)
        public ProcessorPath processorPath = new ProcessorPath();

        @Property(surroundWithTag = false)
        @AbstractCollection(surroundWithTag = false, elementTag = "module", elementValueAttribute = "name")
        public List<String> modules = new ArrayList<>();
    }

    @Tag("sourceOutputDir")
    public static class SourceOutputDir {
        @Attribute("name")
        public @Nullable String name;
    }

    @Tag("sourceTestOutputDir")
    public static class SourceTestOutputDir {
        @Attribute("name")
        public @Nullable String name;
    }

    @Tag("outputRelativeToContentRoot")
    public static class OutputRelativeToContentRoot {
        @Attribute("value")
        public boolean value;
    }

    @Tag("processorPath")
    public static class ProcessorPath {
        @Attribute("useClasspath")
        public boolean useClasspath = true;

        @Property(surroundWithTag = false)
        @AbstractCollection(surroundWithTag = false, elementTag = "entry", elementValueAttribute = "name")
        public List<String> entries = new ArrayList<>();
    }

    @Attribute("compiler")
    public String compiler = JavaCompilerConfiguration.DEFAULT_COMPILER;

    @Attribute("add-not-null-assertions")
    public boolean addNotNullAssertions;

    @Tag("annotation-processing")
    @AbstractCollection(surroundWithTag = false)
    public List<Profile> profiles = new ArrayList<>();
}
