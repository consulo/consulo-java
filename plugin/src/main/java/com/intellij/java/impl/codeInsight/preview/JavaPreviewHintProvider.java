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
package com.intellij.java.impl.codeInsight.preview;

import com.intellij.java.language.patterns.PsiExpressionPattern;
import com.intellij.java.language.patterns.PsiJavaPatterns;
import com.intellij.java.language.patterns.PsiMethodPattern;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.language.editor.ui.preview.PreviewHintProvider;
import consulo.language.pattern.PlatformPatterns;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiFileSystemItem;
import consulo.language.psi.PsiReference;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.ui.ColorBox;
import consulo.ui.Component;
import consulo.ui.ImageBox;
import consulo.ui.Label;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.RGBColor;
import consulo.ui.image.Image;
import consulo.ui.layout.VerticalLayout;
import consulo.util.collection.ArrayUtil;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.xml.util.ColorSampleLookupValue;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.Set;

/**
 * Shift-hover preview of a colour or an image in java code. What to show is found from the PSI in background; the
 * component is made of it on the UI thread.
 *
 * @author yole
 */
@ExtensionImpl
public class JavaPreviewHintProvider implements PreviewHintProvider<JavaPreviewHintProvider.Preview> {
  /**
   * What was found in the code, with no PSI in it.
   */
  public sealed interface Preview {
  }

  private record ColorPreview(RGBColor color) implements Preview {
  }

  private record ImagePreview(Image.ImageType type, byte[] bytes) implements Preview {
  }

  private static final String COLOR_CLASS = "java.awt.Color";
  private static final Set<String> IMAGE_EXTENSIONS = Set.of("png", "jpg", "jpeg", "gif", "bmp");
  // a bigger image is not read for a hover
  private static final long MAX_IMAGE_SIZE = 4 * 1024 * 1024;

  private static final PsiMethodPattern DECODE_METHOD = PsiJavaPatterns.psiMethod().definedInClass(COLOR_CLASS).withName("decode");
  private static final PsiExpressionPattern.Capture<PsiExpression> DECODE_METHOD_CALL_PARAMETER = PsiJavaPatterns.psiExpression().methodCallParameter(0, DECODE_METHOD);
  private static final PsiMethodPattern GET_COLOR_METHOD = PsiJavaPatterns.psiMethod().definedInClass(COLOR_CLASS).withName("getColor");
  private static final PsiExpressionPattern.Capture<PsiExpression> GET_METHOD_CALL_PARAMETER = PsiJavaPatterns.psiExpression().methodCallParameter(0, GET_COLOR_METHOD);

  private static boolean isInsideDecodeOrGetColorMethod(PsiElement element) {
    if (element instanceof PsiJavaToken && ((PsiJavaToken) element).getTokenType() == JavaTokenType.STRING_LITERAL) {
      element = element.getParent();
    }

    return DECODE_METHOD_CALL_PARAMETER.accepts(element) || GET_METHOD_CALL_PARAMETER.accepts(element);
  }

  @Override
  @RequiredReadAction
  public boolean isSupportedFile(PsiFile file) {
    return file instanceof PsiJavaFile;
  }

  @Override
  @RequiredUIAccess
  public Component createPreviewComponent(Preview preview) {
    if (preview instanceof ColorPreview colorPreview) {
      return ColorBox.create(colorPreview.color());
    }
    ImagePreview imagePreview = (ImagePreview) preview;
    LocalizeValue size = LocalizeValue.of(StringUtil.formatFileSize(imagePreview.bytes().length));
    try {
      VerticalLayout layout = VerticalLayout.create();
      layout.add(ImageBox.create(Image.fromBytes(imagePreview.type(), imagePreview.bytes())));
      layout.add(Label.create(size));
      return layout;
    }
    catch (IOException e) {
      return Label.create(size);
    }
  }

  @Override
  @RequiredReadAction
  public @Nullable Preview findPreview(PsiElement element) {
    RGBColor color = findColor(element);
    if (color != null) {
      return new ColorPreview(color);
    }

    if (PlatformPatterns.psiElement().withParent(PlatformPatterns.psiElement(PsiLiteralExpression.class)).accepts(element)) {
      return findImage(element.getParent());
    }

    return null;
  }

  @RequiredReadAction
  private static @Nullable ImagePreview findImage(@Nullable PsiElement literal) {
    if (literal == null) {
      return null;
    }
    for (PsiReference reference : literal.getReferences()) {
      if (reference.resolve() instanceof PsiFileSystemItem item && !item.isDirectory()) {
        VirtualFile file = item.getVirtualFile();
        String extension = file == null ? null : file.getExtension();
        if (extension == null || !IMAGE_EXTENSIONS.contains(StringUtil.toLowerCase(extension)) || file.getLength() > MAX_IMAGE_SIZE) {
          continue;
        }
        try {
          return new ImagePreview(Image.ImageType.fromExtension(extension), file.contentsToByteArray());
        }
        catch (IOException ignored) {
          // nothing to show
        }
      }
    }
    return null;
  }

  @RequiredReadAction
  private static @Nullable RGBColor findColor(PsiElement element) {
    PsiNewExpression psiNewExpression = PsiTreeUtil.getParentOfType(element, PsiNewExpression.class);

    if (psiNewExpression != null) {
      PsiJavaCodeReferenceElement referenceElement = PsiTreeUtil.getChildOfType(psiNewExpression, PsiJavaCodeReferenceElement.class);

      if (referenceElement != null) {
        PsiReference reference = referenceElement.getReference();

        if (reference != null) {
          PsiElement psiElement = reference.resolve();

          if (psiElement instanceof PsiClass && COLOR_CLASS.equals(((PsiClass) psiElement).getQualifiedName())) {
            PsiExpressionList argumentList = psiNewExpression.getArgumentList();

            if (argumentList != null) {
              PsiExpression[] expressions = argumentList.getExpressions();
              int[] values = ArrayUtil.newIntArray(expressions.length);
              float[] values2 = new float[expressions.length];
              int i = 0;
              int j = 0;

              PsiConstantEvaluationHelper helper = JavaPsiFacade.getInstance(element.getProject()).getConstantEvaluationHelper();
              for (PsiExpression each : expressions) {
                Object o = helper.computeConstantExpression(each);
                if (o instanceof Integer) {
                  values[i] = ((Integer) o).intValue();
                  if (expressions.length != 1) {
                    values[i] = values[i] > 255 ? 255 : values[i] < 0 ? 0 : values[i];
                  }

                  i++;
                } else if (o instanceof Float) {
                  values2[j] = ((Float) o).floatValue();
                  values2[j] = values2[j] > 1 ? 1 : values2[j] < 0 ? 0 : values2[j];
                  j++;
                }
              }


              RGBColor c = null;
              if (i == expressions.length) {
                if (i == 1 && values[0] > 255) {
                  c = RGBColor.fromRGBValue(values[0]);
                } else {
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
              } else if (j == expressions.length) {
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

              if (c != null) {
                return c;
              }
            }
          }
        }
      }
    }

    if (isInsideDecodeOrGetColorMethod(element)) {
      String color = StringUtil.unquoteString(element.getText());
      try {
        return RGBColor.decode(color);
      } catch (NumberFormatException ignore) {
      }
    }

    if (PlatformPatterns.psiElement(PsiIdentifier.class).withParent(PlatformPatterns.psiElement(PsiReferenceExpression.class)).accepts(element)) {
      PsiReference reference = element.getParent().getReference();

      if (reference != null) {
        PsiElement psiElement = reference.resolve();

        if (psiElement instanceof PsiField) {
          if (COLOR_CLASS.equals(((PsiField) psiElement).getContainingClass().getQualifiedName())) {
            String colorName = ((PsiField) psiElement).getName().toLowerCase().replace("_", "");
            String hex = ColorSampleLookupValue.getHexCodeForColorName(colorName);
            return hex == null ? null : RGBColor.decode("0x" + hex.substring(1));
          }
        }
      }
    }

    return null;
  }
}
