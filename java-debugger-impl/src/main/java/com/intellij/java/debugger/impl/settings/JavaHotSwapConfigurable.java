/*
 * Copyright 2000-2014 JetBrains s.r.o.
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

import com.intellij.java.debugger.localize.JavaDebuggerLocalize;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.SimpleConfigurableByProperties;
import consulo.disposer.Disposable;
import consulo.java.language.localize.JavaLanguageLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.RadioGroup;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.LabeledBuilder;

import java.util.function.Supplier;

class JavaHotSwapConfigurable extends SimpleConfigurableByProperties implements SearchableConfigurable {
    private static final String ID = "reference.idesettings.debugger.hotswap";

    private final Supplier<DebuggerSettings> mySettingsSupplier;

    JavaHotSwapConfigurable(Supplier<DebuggerSettings> settingsSupplier) {
        mySettingsSupplier = settingsSupplier;
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return JavaLanguageLocalize.javaLanguageDisplayName();
    }

    @Override
    public String getHelpTopic() {
        return ID;
    }

    @Override
    @RequiredUIAccess
    protected Component createLayout(PropertyBuilder propertyBuilder, Disposable uiDisposable) {
        DebuggerSettings settings = mySettingsSupplier.get();

        VerticalLayout layout = VerticalLayout.create();

        CheckBox compileBeforeHotswap = CheckBox.create(JavaDebuggerLocalize.labelDebuggerHotswapConfigurableCompileBeforeHotswap());
        layout.add(compileBeforeHotswap);
        propertyBuilder.add(
            compileBeforeHotswap,
            () -> settings.COMPILE_BEFORE_HOTSWAP,
            value -> settings.COMPILE_BEFORE_HOTSWAP = value
        );

        CheckBox hangWarning = CheckBox.create(JavaDebuggerLocalize.labelDebuggerHotswapConfigurableEnableVmHangWarning());
        layout.add(hangWarning);
        propertyBuilder.add(
            hangWarning,
            () -> settings.HOTSWAP_HANG_WARNING_ENABLED,
            value -> settings.HOTSWAP_HANG_WARNING_ENABLED = value
        );

        CheckBox hotswapInBackground = CheckBox.create(JavaDebuggerLocalize.labelDebuggerHotswapConfigurableHotswapBackground());
        layout.add(hotswapInBackground);
        propertyBuilder.add(
            hotswapInBackground,
            () -> settings.HOTSWAP_IN_BACKGROUND,
            value -> settings.HOTSWAP_IN_BACKGROUND = value
        );

        RadioGroup<String> runHotswap = RadioGroup.create();
        HorizontalLayout runHotswapLayout = HorizontalLayout.create();
        runHotswapLayout.add(runHotswap.newButton(
            JavaDebuggerLocalize.labelDebuggerHotswapConfigurableAlways(),
            DebuggerSettings.RUN_HOTSWAP_ALWAYS
        ));
        runHotswapLayout.add(runHotswap.newButton(
            JavaDebuggerLocalize.labelDebuggerHotswapConfigurableNever(),
            DebuggerSettings.RUN_HOTSWAP_NEVER
        ));
        runHotswapLayout.add(runHotswap.newButton(
            JavaDebuggerLocalize.labelDebuggerHotswapConfigurableAsk(),
            DebuggerSettings.RUN_HOTSWAP_ASK
        ));
        layout.add(LabeledBuilder.sided(JavaDebuggerLocalize.labelDebuggerHotswapConfigurableReloadClasses(), runHotswapLayout));
        propertyBuilder.add(
            runHotswap,
            () -> getRunHotswap(settings),
            value -> settings.RUN_HOTSWAP_AFTER_COMPILE = value
        );

        return layout;
    }

    /**
     * What is not known is asked.
     */
    private static String getRunHotswap(DebuggerSettings settings) {
        String value = settings.RUN_HOTSWAP_AFTER_COMPILE;
        return DebuggerSettings.RUN_HOTSWAP_ALWAYS.equals(value) || DebuggerSettings.RUN_HOTSWAP_NEVER.equals(value)
            ? value
            : DebuggerSettings.RUN_HOTSWAP_ASK;
    }
}
