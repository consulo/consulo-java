/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package com.intellij.java.debugger.impl.settings;

import com.intellij.java.debugger.impl.ui.tree.render.NodeRenderer;
import com.intellij.java.debugger.localize.JavaDebuggerLocalize;
import consulo.configurable.Configurable;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.SimpleConfigurable;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * The renderers of the user: their list, and what is shown for a value by the selected one.
 */
public final class UserRenderersConfigurable extends SimpleConfigurable<UserRenderersPanel>
    implements SearchableConfigurable, Configurable.NoScroll {
    private static final String ID = "reference.idesettings.debugger.typerenderers";

    private final Supplier<NodeRendererSettings> mySettingsSupplier;

    private @Nullable UserRenderersPanel myPanel;

    public UserRenderersConfigurable(Supplier<NodeRendererSettings> settingsSupplier) {
        mySettingsSupplier = settingsSupplier;
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return JavaDebuggerLocalize.userRenderersConfigurableDisplayName();
    }

    @Override
    public String getHelpTopic() {
        return ID;
    }

    /**
     * Adds a renderer to the page which is shown, it is saved with the page.
     */
    @RequiredUIAccess
    public void addRenderer(NodeRenderer renderer) {
        UserRenderersPanel panel = myPanel;
        if (panel != null) {
            panel.addRenderer(renderer);
        }
    }

    @Override
    @RequiredUIAccess
    protected UserRenderersPanel createPanel(Disposable uiDisposable) {
        UserRenderersPanel panel = new UserRenderersPanel(mySettingsSupplier, uiDisposable);
        myPanel = panel;
        return panel;
    }

    @Override
    @RequiredUIAccess
    protected boolean isModified(UserRenderersPanel panel) {
        return panel.isModified(mySettingsSupplier.get());
    }

    @Override
    @RequiredUIAccess
    protected void apply(UserRenderersPanel panel) {
        panel.apply(mySettingsSupplier.get());
    }

    @Override
    @RequiredUIAccess
    protected void reset(UserRenderersPanel panel) {
        panel.reset(mySettingsSupplier.get());
    }

    @Override
    @RequiredUIAccess
    protected void disposeUIResources(UserRenderersPanel panel) {
        myPanel = null;
    }
}
