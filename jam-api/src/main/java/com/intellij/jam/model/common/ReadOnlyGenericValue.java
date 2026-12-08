/*
 * Copyright 2000-2007 JetBrains s.r.o.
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
package com.intellij.jam.model.common;

import com.intellij.java.language.psi.PsiClass;
import consulo.language.psi.PsiNamedElement;
import consulo.language.psi.PsiPackage;
import consulo.xml.dom.GenericValue;

/**
 * @author peter
 */
public abstract class ReadOnlyGenericValue<T> implements GenericValue<T> {

  public static GenericValue<?> NULL = getInstance(null);
  public static <T> GenericValue<T> nullInstance() { return (GenericValue<T>)NULL; }

  public static <T> GenericValue<T> getInstance(final T value) {
    return new ReadOnlyGenericValue<T>() {
      public T getValue() {
        return value;
      }
    };
  }

  public static <T> GenericValue<T> getInstance(final T value, final String stringValue) {
      return new ReadOnlyGenericValue<T>() {
        @Override
        public String getStringValue() {
          return stringValue;
        }

        public T getValue() {
          return value;
        }
      };
    }

  public final void setStringValue( String value) {
    throw new UnsupportedOperationException("Model is read-only");
  }

  public String getStringValue() {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
T value = getValue();
    if (value == null) return null;
    if (value instanceof String) return (String)value;
    if (value instanceof PsiClass) return ((PsiClass)value).getQualifiedName();
    if (value instanceof PsiPackage) return ((PsiPackage)value).getQualifiedName();
    if (value instanceof PsiNamedElement) return ((PsiNamedElement)value).getName();
    return value.toString();
  }

  public final void setValue( T value) {
    throw new UnsupportedOperationException("Model is read-only");
  }

  public String toString() {
    return getStringValue();
  }

  @Override
  public boolean equals( Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Object value1 = ((ReadOnlyGenericValue)o).getValue();
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Object value = getValue();
    if (value != null ? !value.equals(value1) : value1 != null) return false;

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Object str1 = ((ReadOnlyGenericValue)o).getStringValue();
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Object str = getStringValue();
    if (str != null ? !str.equals(str1) : str1 != null) return false;

    return true;
  }

  @Override
  public int hashCode() {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Object value = getValue();
    if (value != null) return value.hashCode();

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String str = getStringValue();
    return str != null ? str.hashCode() : 0;
  }
}
