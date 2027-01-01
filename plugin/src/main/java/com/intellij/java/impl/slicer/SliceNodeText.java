/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package com.intellij.java.impl.slicer;

import com.intellij.java.language.psi.PsiAnonymousClass;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiSubstitutor;
import com.intellij.java.language.psi.util.PsiFormatUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.ex.util.TextAttributeUtil;
import consulo.ui.style.StandardColors;
import consulo.usage.TextChunk;
import consulo.usage.UsageTreeColors;
import consulo.usage.UsageTreeColorsScheme;
import consulo.usage.localize.UsageLocalize;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What a node of the data flow shows. It is made with the node in background, as the code is read for it.
 */
public class SliceNodeText {
    private record Part(String text, TextAttribute attribute) {
    }

    private final List<Part> myParts = new ArrayList<>();
    private @Nullable String myTooltip;

    public void append(String text, TextAttribute attribute) {
        myParts.add(new Part(text, attribute));
    }

    public void setTooltip(@Nullable String tooltip) {
        myTooltip = tooltip;
    }

    void appendInvalid() {
        append(
            UsageLocalize.nodeInvalid().get() + " ",
            TextAttributeUtil.toTextAttribute(
                UsageTreeColorsScheme.getInstance().getScheme().getAttributes(UsageTreeColors.INVALID_PREFIX)
            )
        );
    }

    void appendChunk(TextChunk chunk) {
        append(chunk.getText(), TextAttributeUtil.toTextAttribute(chunk.getSimpleAttributesIgnoreBackground()));
    }

    @RequiredReadAction
    void appendUsage(SliceUsage sliceUsage) {
        boolean isForcedLeaf = sliceUsage instanceof SliceDereferenceUsage;
        for (TextChunk textChunk : sliceUsage.getPresentation().getText()) {
            if (isForcedLeaf) {
                TextAttribute attribute = TextAttributeUtil.toTextAttribute(textChunk.getSimpleAttributesIgnoreBackground());
                append(textChunk.getText(), new TextAttribute(attribute.getStyle(), StandardColors.LIGHT_GRAY));
            }
            else {
                appendChunk(textChunk);
            }
        }

        String location = getLocation(sliceUsage.getElement());
        if (location != null) {
            append(" in " + location, TextAttribute.GRAY);
        }
        setTooltip(sliceUsage.getPresentation().getTooltipText());
    }

    @RequiredReadAction
    private static @Nullable String getLocation(@Nullable PsiElement element) {
        PsiMethod method;
        PsiClass aClass;
        while (true) {
            method = PsiTreeUtil.getParentOfType(element, PsiMethod.class);
            aClass = method == null ? PsiTreeUtil.getParentOfType(element, PsiClass.class) : method.getContainingClass();
            if (aClass instanceof PsiAnonymousClass) {
                element = aClass;
            }
            else {
                break;
            }
        }
        if (method != null) {
            return PsiFormatUtil.formatMethod(
                method,
                PsiSubstitutor.EMPTY,
                PsiFormatUtil.SHOW_NAME | PsiFormatUtil.SHOW_PARAMETERS | PsiFormatUtil.SHOW_CONTAINING_CLASS,
                PsiFormatUtil.SHOW_TYPE,
                2
            );
        }
        return aClass != null ? PsiFormatUtil.formatClass(aClass, PsiFormatUtil.SHOW_NAME) : null;
    }

    void render(TextItemPresentation presentation) {
        for (Part part : myParts) {
            presentation.append(part.text(), part.attribute());
        }
        if (myTooltip != null) {
            presentation.withTooltip(LocalizeValue.of(myTooltip));
        }
    }

    String getPlainText() {
        StringBuilder text = new StringBuilder();
        for (Part part : myParts) {
            text.append(part.text());
        }
        return text.toString();
    }
}
