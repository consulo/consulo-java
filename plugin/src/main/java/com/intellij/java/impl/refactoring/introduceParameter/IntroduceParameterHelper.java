// Copyright 2000-2022 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package com.intellij.java.impl.refactoring.introduceParameter;

import com.intellij.java.language.psi.PsiParameter;
import consulo.codeEditor.Inlay;
import consulo.codeEditor.InlayContent;
import consulo.codeEditor.InlayContentSegment;
import consulo.codeEditor.event.EditorMouseEvent;
import consulo.colorScheme.TextAttributesKey;
import consulo.java.localize.JavaLocalize;
import consulo.language.editor.refactoring.rename.inplace.SelectableInlayPresentation;
import consulo.language.editor.refactoring.rename.inplace.VirtualTemplateElement;
import consulo.language.editor.template.TemplateState;
import consulo.localize.LocalizeValue;
import consulo.navigation.NavigationRunner;
import consulo.ui.annotation.RequiredUIAccess;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static consulo.codeEditor.DefaultLanguageHighlighterColors.INLINE_PARAMETER_HINT_CURRENT;
import static consulo.codeEditor.DefaultLanguageHighlighterColors.INLINE_REFACTORING_SETTINGS_DEFAULT;

public final class IntroduceParameterHelper {
    private IntroduceParameterHelper() {
    }

    public static Runnable onClickCallback(PsiParameter psiParameter) {
        return () -> NavigationRunner.navigate(psiParameter.getProject(), psiParameter, true);
    }

    /**
     * A button after the name of the parameter which says whether the method is kept as a delegate with the old
     * signature; a click or the shortcut of {@link VirtualTemplateElement#SELECT_ACTION_ID} flips it.
     *
     * @param selectionListener told whether a delegate is made each time the button is flipped
     */
    public static SelectableInlayPresentation createDelegatePresentation(
        TemplateState templateState,
        LocalizeValue title,
        Consumer<Boolean> selectionListener
    ) {
        DelegatePresentation presentation = new DelegatePresentation(title);
        presentation.addSelectionListener(selectionListener::accept);

        VirtualTemplateElement templateElement = state -> presentation.flipState();
        VirtualTemplateElement.installOnTemplate(templateState, templateElement);
        return presentation;
    }

    /**
     * The title of the button on the background of the settings buttons while no delegate is made, and on the
     * background of the current parameter hint once it is.
     */
    private static final class DelegatePresentation implements SelectableInlayPresentation {
        private final LocalizeValue myTitle;
        private final List<SelectionListener> mySelectionListeners = new ArrayList<>();
        private boolean myDelegate;

        private DelegatePresentation(LocalizeValue title) {
            myTitle = title;
        }

        @RequiredUIAccess
        private void flipState() {
            setSelected(!myDelegate);
        }

        @Override
        public boolean isSelected() {
            return myDelegate;
        }

        @Override
        @RequiredUIAccess
        public void setSelected(boolean selected) {
            myDelegate = selected;
            for (SelectionListener listener : List.copyOf(mySelectionListeners)) {
                listener.selectionChanged(selected);
            }
        }

        @Override
        public void addSelectionListener(SelectionListener listener) {
            mySelectionListeners.add(listener);
        }

        @Override
        public InlayContent getContent(Inlay<?> inlay) {
            TextAttributesKey attributes = myDelegate ? INLINE_PARAMETER_HINT_CURRENT : INLINE_REFACTORING_SETTINGS_DEFAULT;
            return InlayContent.of(List.of(InlayContentSegment.of(myTitle.get(), attributes)));
        }

        @Override
        public boolean hasClickAction(Inlay<?> inlay, int segmentIndex) {
            return true;
        }

        @Override
        public boolean hasPlainClickAction(Inlay<?> inlay, int segmentIndex) {
            return true;
        }

        @Override
        public LocalizeValue getTooltip(Inlay<?> inlay, int segmentIndex) {
            return JavaLocalize.introduceParameterInlayTooltipDelegate();
        }

        @Override
        @RequiredUIAccess
        public void handleClick(Inlay<?> inlay, int segmentIndex, EditorMouseEvent event, boolean controlDown) {
            flipState();
        }
    }
}
