/**
 * @author VISTALL
 * @since 2022-12-05
 */
open module consulo.java.debugger.impl {
    requires transitive consulo.java.debugger.api;
    requires consulo.java.language.impl;
    requires consulo.java.indexing.impl;
    requires consulo.java.analysis.impl;
    requires consulo.java.compiler.api;
    requires consulo.java.rt.common;
    requires consulo.ide.api;
    requires consulo.execution.debug.api;
    requires consulo.language.editor.refactoring.api;
    requires consulo.language.inject.advanced.api;
    requires consulo.ui.ex.api;
    requires consulo.compiler.api;
    requires consulo.language.editor.ui.api;
    requires consulo.external.system.api;

    // TODO remove in future
    requires java.desktop;
    // TODO remove in future
    requires consulo.ide.impl;
    requires consulo.find.api;

    requires one.util.streamex;

    requires consulo.internal.jdi;
    requires asm;
    requires asm.analysis;
    requires asm.commons;
    requires asm.tree;
    requires asm.util;

    requires it.unimi.dsi.fastutil;

    exports com.intellij.java.debugger.impl;
    exports com.intellij.java.debugger.impl.actions;
    exports com.intellij.java.debugger.impl.apiAdapters;
    exports com.intellij.java.debugger.impl.breakpoints;
    exports com.intellij.java.debugger.impl.breakpoints.properties;
    exports com.intellij.java.debugger.impl.classFilter;
    exports com.intellij.java.debugger.impl.codeinsight;
    exports com.intellij.java.debugger.impl.descriptors.data;
    exports com.intellij.java.debugger.impl.engine;
    exports com.intellij.java.debugger.impl.engine.evaluation;
    exports com.intellij.java.debugger.impl.engine.evaluation.expression;
    exports com.intellij.java.debugger.impl.engine.events;
    exports com.intellij.java.debugger.impl.engine.requests;
    exports com.intellij.java.debugger.impl.externalSystem;
    exports com.intellij.java.debugger.impl.jdi;
    exports com.intellij.java.debugger.impl.settings;
    exports com.intellij.java.debugger.impl.ui;
    exports com.intellij.java.debugger.impl.ui.breakpoints;
    exports com.intellij.java.debugger.impl.ui.impl;
    exports com.intellij.java.debugger.impl.ui.impl.nodes;
    exports com.intellij.java.debugger.impl.ui.impl.tree;
    exports com.intellij.java.debugger.impl.ui.impl.watch;
    exports com.intellij.java.debugger.impl.ui.tree;
    exports com.intellij.java.debugger.impl.ui.tree.actions;
    exports com.intellij.java.debugger.impl.ui.tree.render;
    exports consulo.java.debugger.impl;
    exports consulo.java.debugger.impl.apiAdapters;
    exports consulo.java.debugger.impl.settings;
}