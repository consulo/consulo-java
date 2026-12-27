/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.intellij.java.impl.psi.codeStyle;

import consulo.language.codeStyle.PackageEntry;
import consulo.language.codeStyle.PackageEntryTable;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStylePropertyGroup;
import consulo.util.xml.serializer.InvalidDataException;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The text form of a list of packages, the same as in {@code .editorconfig} of IntelliJ IDEA: {@code *,|,javax.**,java.**,|,$*}.
 * The imports of modules are {@code @*}. A layout without them has them at the top, and there they are not written.
 * A table is a value of a property, so it must not be changed.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public final class JavaImportLayout {
    private static final String BLANK_LINE = "|";
    private static final String STATIC = "$";
    private static final String MODULE = "@";
    private static final String ALL = "*";

    private JavaImportLayout() {
    }

    public static PackageEntryTable defaultPackages() {
        return of(List.of(new PackageEntry(false, "java.awt", false), new PackageEntry(false, "javax.swing", false)));
    }

    static PackageEntryTable defaultLayout() {
        return of(List.of(
            PackageEntry.ALL_MODULE_IMPORTS,
            PackageEntry.ALL_OTHER_IMPORTS_ENTRY,
            PackageEntry.BLANK_LINE_ENTRY,
            new PackageEntry(false, "javax", true),
            new PackageEntry(false, "java", true),
            PackageEntry.BLANK_LINE_ENTRY,
            PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY
        ));
    }

    /**
     * A property with a list of packages, for the languages which have the imports of Java.
     */
    public static CodeStyleProperty.Builder<PackageEntryTable> packages(
        CodeStylePropertyGroup group,
        String name,
        PackageEntryTable defaultValue
    ) {
        return group.value(name, defaultValue, JavaImportLayout::parse, JavaImportLayout::toText).oldXml(JavaImportLayout::readOldXml);
    }

    public static PackageEntryTable of(List<PackageEntry> entries) {
        PackageEntryTable table = new PackageEntryTable();
        entries.forEach(table::addEntry);
        return table;
    }

    static PackageEntryTable parse(String text) {
        PackageEntryTable table = new PackageEntryTable();
        for (String part : text.split(",")) {
            String item = part.trim();
            if (item.startsWith(BLANK_LINE)) {
                // several of them may stand together
                item.chars().filter(c -> c == '|').forEach(c -> table.addEntry(PackageEntry.BLANK_LINE_ENTRY));
            }
            else if (!item.isEmpty()) {
                PackageEntry entry = parseEntry(item);
                if (entry != null) {
                    table.addEntry(entry);
                }
            }
        }
        return table;
    }

    static PackageEntryTable parseLayout(String text) {
        return withModules(parse(text));
    }

    private static PackageEntryTable withModules(PackageEntryTable layout) {
        if (!List.of(layout.getEntries()).contains(PackageEntry.ALL_MODULE_IMPORTS)) {
            layout.insertEntryAt(PackageEntry.ALL_MODULE_IMPORTS, 0);
        }
        return layout;
    }

    /**
     * @return {@code null} if the text is not a package. The import of a single module has no place of its own
     */
    public static @Nullable PackageEntry parseEntry(String text) {
        boolean isStatic = text.startsWith(STATIC);
        String name = isStatic ? text.substring(STATIC.length()).trim() : text;
        if (name.startsWith(MODULE)) {
            return ALL.equals(name.substring(MODULE.length()).trim()) ? PackageEntry.ALL_MODULE_IMPORTS : null;
        }
        if (ALL.equals(name)) {
            return isStatic ? PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY : PackageEntry.ALL_OTHER_IMPORTS_ENTRY;
        }

        boolean withSubpackages = name.endsWith("**");
        while (name.endsWith(ALL)) {
            name = name.substring(0, name.length() - 1);
        }
        if (name.endsWith(".")) {
            name = name.substring(0, name.length() - 1);
        }
        return name.isEmpty() ? null : new PackageEntry(isStatic, name, withSubpackages);
    }

    static String toText(PackageEntryTable table) {
        return toText(List.of(table.getEntries()));
    }

    static String layoutToText(PackageEntryTable layout) {
        List<PackageEntry> entries = List.of(layout.getEntries());
        boolean startsWithModules = !entries.isEmpty() && entries.getFirst() == PackageEntry.ALL_MODULE_IMPORTS;
        return toText(startsWithModules ? entries.subList(1, entries.size()) : entries);
    }

    private static String toText(List<PackageEntry> entries) {
        List<String> parts = new ArrayList<>();
        for (PackageEntry entry : entries) {
            parts.add(toText(entry));
        }
        return String.join(",", parts);
    }

    public static String toText(PackageEntry entry) {
        if (entry == PackageEntry.BLANK_LINE_ENTRY) {
            return BLANK_LINE;
        }
        if (entry == PackageEntry.ALL_MODULE_IMPORTS) {
            return MODULE + ALL;
        }
        String prefix = entry.isStatic() ? STATIC : "";
        return prefix + (entry.isSpecial() ? ALL : entry.getPackageName() + (entry.isWithSubpackages() ? ".**" : ".*"));
    }

    static @Nullable PackageEntryTable readOldXmlLayout(Element option) {
        PackageEntryTable layout = readOldXml(option);
        return layout == null ? null : withModules(layout);
    }

    static @Nullable PackageEntryTable readOldXml(Element option) {
        Element value = option.getChild("value");
        if (value == null) {
            return null;
        }
        PackageEntryTable table = new PackageEntryTable();
        try {
            table.readExternal(value);
        }
        catch (InvalidDataException e) {
            return null;
        }
        return table;
    }
}
