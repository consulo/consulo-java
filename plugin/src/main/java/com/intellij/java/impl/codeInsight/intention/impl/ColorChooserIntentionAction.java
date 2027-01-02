/*
 * Copyright 2000-2012 JetBrains s.r.o.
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

/*
 * Created by IntelliJ IDEA.
 * User: spleaner
 * Date: Aug 22, 2007
 * Time: 3:44:10 PM
 */
package com.intellij.java.impl.codeInsight.intention.impl;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.patterns.PsiJavaPatterns;
import com.intellij.java.language.patterns.PsiMethodPattern;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.Editor;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.WriteCommandAction;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiManager;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.ui.ColorPickerBuilder;
import consulo.ui.Component;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import consulo.ui.style.StandardColors;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;


/**
 * @author spleaner
 * @author Konstantin Bulenkov
 */
@ExtensionImpl
public class ColorChooserIntentionAction extends BaseColorIntentionAction {
    private static final PsiMethodPattern DECODE_METHOD = PsiJavaPatterns.psiMethod().definedInClass(JAVA_AWT_COLOR).withName("decode");

    private static final PsiMethodPattern GET_COLOR_METHOD = PsiJavaPatterns.psiMethod().definedInClass(JAVA_AWT_COLOR).withName("getColor");

    @Override
    public String getId() {
        return "id.ColorChooserIntentionAction";
    }

    @Override
    public Language getLanguage() {
        return JavaLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.colorChooserDescription();
    }

    @Override
    public LocalizeValue getName() {
        return CodeInsightLocalize.intentionColorChooserDialog();
    }

    @Override
    @RequiredReadAction
    protected @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element) {
        return super.getFixName(context, element) != null || isInsideDecodeOrGetColorMethod(element) ? getName() : null;
    }

    public static boolean isInsideDecodeOrGetColorMethod(PsiElement element) {
        if (element instanceof PsiJavaToken javaToken && javaToken.getTokenType() == JavaTokenType.STRING_LITERAL) {
            element = element.getParent();
        }

        return PsiJavaPatterns.psiExpression().methodCallParameter(0, DECODE_METHOD).accepts(element)
            || PsiJavaPatterns.psiExpression().methodCallParameter(0, GET_COLOR_METHOD).accepts(element);
    }

    @Override
    @RequiredReadAction
    protected void applyFix(IntentionContext context, PsiElement element) {
        Editor editor = context.editor();
        if (!FileModificationService.getInstance().preparePsiElementForWrite(element)) {
            return;
        }

        Component editorComponent = editor.getUIComponent();
        if (isInsideDecodeOrGetColorMethod(element)) {
            invokeForMethodParam(editorComponent, element);
        }
        else {
            invokeForConstructor(editorComponent, element);
        }
    }

    @RequiredReadAction
    private void invokeForMethodParam(Component editorComponent, PsiElement element) {
        PsiLiteralExpression literal = PsiTreeUtil.getParentOfType(element, PsiLiteralExpression.class);
        if (literal == null) {
            return;
        }
        String text = StringUtil.unquoteString(literal.getText());
        int radix = text.startsWith("0x") || text.startsWith("0X") || text.startsWith("#") ? 16 : text.startsWith("0") ? 8 : 10;
        String hexPrefix = radix == 16 ? text.startsWith("#") ? "#" : text.substring(0, 2) : null;

        ColorValue oldColor;
        try {
            oldColor = RGBColor.decode(text);
        }
        catch (NumberFormatException e) {
            oldColor = StandardColors.GRAY;
        }

        ColorValue temp = oldColor;

        ColorPickerBuilder.create()
            .withTitle(getName())
            .withColor(temp)
            .showAsync(editorComponent)
            .whenComplete((colorValue, throwable) -> {
                if (colorValue == null) {
                    return;
                }

                WriteCommandAction.runWriteCommandAction(element.getProject(), () -> {
                    int colorRGB = RGBColor.toRGBValue(colorValue.toRGB());
                    int rgb = colorRGB - ((255 & 0xFF) << 24);
                    if (rgb != RGBColor.toRGBValue(temp.toRGB())) {
                        String newText = radix == 16 ? hexPrefix + String.format("%6s", Integer.toHexString(rgb)).replace(' ', '0') : radix == 8 ? "0" + Integer.toOctalString(rgb) : Integer.toString(rgb);
                        PsiManager manager = literal.getManager();
                        PsiElementFactory factory = JavaPsiFacade.getInstance(manager.getProject()).getElementFactory();
                        PsiExpression newLiteral = factory.createExpressionFromText("\"" + newText + "\"", literal);
                        literal.replace(newLiteral);
                    }
                });
            });
    }

    private void invokeForConstructor(Component editorComponent, PsiElement element) {
        PsiNewExpression expression = PsiTreeUtil.getParentOfType(element, PsiNewExpression.class);
        if (expression == null) {
            return;
        }

        ColorValue c = null;

        PsiExpressionList argumentList = expression.getArgumentList();
        if (argumentList != null) {
            PsiExpression[] expressions = argumentList.getExpressions();
            int[] values = new int[expressions.length];
            float[] values2 = new float[expressions.length];
            int i = 0;
            int j = 0;
            for (PsiExpression each : expressions) {
                if (each instanceof PsiLiteralExpression literalExpression) {
                    Object o = literalExpression.getValue();
                    if (o instanceof Integer intValue) {
                        values[i] = intValue;
                        i++;
                    }
                    else if (o instanceof Float floatValue) {
                        values2[j] = floatValue;
                        j++;
                    }
                }
            }

            try {
                if (i == expressions.length) {
                    switch (values.length) {
                        case 1:
                            c = RGBColor.fromRGBValue(values[0]);
                            break;
                        case 3:
                            c = new RGBColor(values[0], values[1], values[2]);
                            break;
                        case 4:
                            c = new RGBColor(values[0], values[1], values[2], values[3]);
                            break;
                        default:
                            break;
                    }
                }
                else if (j == expressions.length) {
                    switch (values2.length) {
                        case 3:
                            c = RGBColor.fromFloatValues(values2[0], values2[1], values2[2]);
                            break;
                        case 4:
                            c = RGBColor.fromFloatValues(values2[0], values2[1], values2[2], values2[3]);
                            break;
                        default:
                            break;
                    }
                }
            }
            catch (Exception e) {
                c = StandardColors.GRAY;
            }
        }

        c = (c == null) ? StandardColors.GRAY : c;

        replaceColor(editorComponent, expression, c);
    }

    private void replaceColor(Component editorComponent, PsiNewExpression expression, ColorValue oldColor) {
        ColorPickerBuilder.create()
            .withTitle(getName())
            .withColor(oldColor)
            .withAlpha()
            .showAsync(editorComponent)
            .whenComplete((colorValue, throwable) -> {
                if (colorValue == null) {
                    return;
                }

                RGBColor rgb = colorValue.toRGB();
                WriteCommandAction.runWriteCommandAction(expression.getProject(), () -> {
                    PsiManager manager = expression.getManager();
                    PsiElementFactory factory = JavaPsiFacade.getInstance(manager.getProject()).getElementFactory();
                    PsiExpression newCall = factory.createExpressionFromText("new " + JAVA_AWT_COLOR + "(" + rgb.getRed() + ", " + rgb.getGreen() + ", " + rgb.getBlue() + (rgb.getAlpha() < 255 ? ", " + rgb.getAlpha() : "") + ")", expression);
                    PsiElement insertedElement = expression.replace(newCall);
                    CodeStyleManager codeStyleManager = CodeStyleManager.getInstance(manager.getProject());
                    codeStyleManager.reformat(insertedElement);
                });
            });
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }
}
