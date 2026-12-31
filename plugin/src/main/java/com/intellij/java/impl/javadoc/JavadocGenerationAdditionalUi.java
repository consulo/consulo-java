// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package com.intellij.java.impl.javadoc;

import com.intellij.java.language.psi.PsiKeyword;
import consulo.disposer.Disposable;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.java.language.localize.JavadocLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.ui.util.Indenter;
import org.jspecify.annotations.Nullable;

final class JavadocGenerationAdditionalUi {
    final CheckBox myIncludeLibraryCb;

    final FileChooserTextBoxBuilder.Controller myTfOutputDir;

    private final ComboBox<String> myScopeCombo;

    final CheckBox myHierarchy;
    final CheckBox myNavigator;
    final CheckBox myIndex;
    final CheckBox mySeparateIndex;

    final CheckBox myTagUse;
    final CheckBox myTagAuthor;
    final CheckBox myTagVersion;
    final CheckBox myTagDeprecated;
    final CheckBox myDeprecatedList;

    final TextBox myLocaleTextField;
    final TextBox myOtherOptionsField;
    final TextBox myHeapSizeField;

    final CheckBox myOpenInBrowserCheckBox;

    private final Component myComponent;

    @RequiredUIAccess
    JavadocGenerationAdditionalUi(Disposable uiDisposable) {
        myIncludeLibraryCb = CheckBox.create(LocalizeValue.localizeTODO("Include JDK and library sources in -sourcepath"));

        myTfOutputDir = FileChooserTextBoxBuilder.create(null)
            .dialogTitle(JavadocLocalize.javadocGenerateOutputDirectoryBrowse())
            .fileChooserDescriptor(FileChooserDescriptorFactory.createSingleFolderDescriptor())
            .uiDisposable(uiDisposable)
            .build();

        myScopeCombo = ComboBox.create(PsiKeyword.PUBLIC, PsiKeyword.PROTECTED, PsiKeyword.PACKAGE, PsiKeyword.PRIVATE);

        myHierarchy = CheckBox.create(JavadocLocalize.javadocGenerateOptionsHierarchy());
        myNavigator = CheckBox.create(JavadocLocalize.javadocGenerateOptionsNavigator());
        myIndex = CheckBox.create(JavadocLocalize.javadocGenerateOptionsIndex());
        mySeparateIndex = CheckBox.create(JavadocLocalize.javadocGenerateOptionsIndexPerLetter());
        enableIf(mySeparateIndex, myIndex);

        myTagUse = CheckBox.create(LocalizeValue.of("@use"));
        myTagAuthor = CheckBox.create(LocalizeValue.of("@author"));
        myTagVersion = CheckBox.create(LocalizeValue.of("@version"));
        myTagDeprecated = CheckBox.create(LocalizeValue.of("@deprecated"));
        myDeprecatedList = CheckBox.create(JavadocLocalize.javadocGenerateTagListDeprecated());
        enableIf(myDeprecatedList, myTagDeprecated);

        myLocaleTextField = TextBox.create();
        myOtherOptionsField = TextBox.create();
        myHeapSizeField = TextBox.create();

        myOpenInBrowserCheckBox = CheckBox.create(JavadocLocalize.javadocGenerateOpenInBrowser());

        VerticalLayout options = VerticalLayout.create();
        options.add(myHierarchy);
        options.add(myNavigator);
        options.add(myIndex);
        options.add(Indenter.indent(mySeparateIndex));

        VerticalLayout tags = VerticalLayout.create();
        tags.add(myTagUse);
        tags.add(myTagAuthor);
        tags.add(myTagVersion);
        tags.add(myTagDeprecated);
        tags.add(Indenter.indent(myDeprecatedList));

        HorizontalLayout columns = HorizontalLayout.create();
        columns.add(options);
        columns.add(tags);

        FormBuilder output = FormBuilder.create();
        output.addLabeled(JavadocLocalize.javadocGenerateOutputDirectory(), myTfOutputDir.getComponent());
        output.addLabeled(LocalizeValue.localizeTODO("Visibility level:"), myScopeCombo);

        FormBuilder arguments = FormBuilder.create();
        arguments.addLabeled(JavadocLocalize.javadocGenerateLocale(), myLocaleTextField);
        arguments.addLabeled(JavadocLocalize.javadocGenerateArguments(), myOtherOptionsField);
        arguments.addLabeled(JavadocLocalize.javadocGenerateHeapSize(), myHeapSizeField);

        VerticalLayout layout = VerticalLayout.create();
        layout.add(myIncludeLibraryCb);
        layout.add(output.build());
        layout.add(columns);
        layout.add(arguments.build());
        layout.add(myOpenInBrowserCheckBox);

        myComponent = LabeledLayout.create(LocalizeValue.localizeTODO("Javadoc Options"), layout);
    }

    @RequiredUIAccess
    private static void enableIf(CheckBox checkBox, CheckBox condition) {
        checkBox.setEnabled(condition.getValueOrError());
        condition.addValueListener(event -> checkBox.setEnabled(condition.getValueOrError()));
    }

    Component getComponent() {
        return myComponent;
    }

    @RequiredUIAccess
    void setScope(@Nullable String scope) {
        if (PsiKeyword.PUBLIC.equals(scope) || PsiKeyword.PROTECTED.equals(scope) || PsiKeyword.PRIVATE.equals(scope)) {
            myScopeCombo.setValue(scope);
        }
        else {
            myScopeCombo.setValue(PsiKeyword.PACKAGE);
        }
    }

    @Nullable String getScope() {
        return myScopeCombo.getValue();
    }
}
