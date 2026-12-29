/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

public class Main {
  private static int $noinline$search(String text, int needle, int start) {
    return text.indexOf(needle, start);
  }

  private static int $noinline$compare(String lhs, String rhs) {
    return lhs.compareTo(rhs);
  }

  private static void checkComparison(String ascii, String wide, int expected) {
    if ($noinline$compare(ascii, wide) != expected ||
        $noinline$compare(wide, ascii) != -expected) {
      throw new AssertionError("mixed compare, length=" + ascii.length()
          + " wide length=" + wide.length() + " expected=" + expected);
    }
  }

  private static void testMixedComparison() {
    for (int length = 0; length <= 65; ++length) {
      char[] data = new char[length];
      java.util.Arrays.fill(data, 'a');
      String ascii = new String(data);
      checkComparison(ascii, ascii + '\u4e00', -1);
      for (int i = 0; i < length; ++i) {
        for (char ch : new char[] {0, 'b', '\u4e00', '\ud800', '\uffff'}) {
          data[i] = ch;
          // The suffix forces wide storage even when the first mismatch is ASCII.
          checkComparison(ascii, new String(data) + '\u4e00', 'a' - ch);
          data[i] = 'a';
        }
      }
    }
  }

  public static void main(String[] args) {
    testMixedComparison();
    for (char fill : new char[] {'a', '\u4e00'}) {
      for (int length = 0; length <= 65; ++length) {
        char[] data = new char[length];
        for (int position = 0; position <= length; ++position) {
          java.util.Arrays.fill(data, fill);
          if (position < length) {
            data[position] = ':';
          }
          if (position + 3 < length) {
            data[position + 3] = ':';
          }
          String text = new String(data);
          for (int start : new int[] {Integer.MIN_VALUE, -1, 0, 1, 7, 8, 15, 16, position,
                                      position + 1, length - 1, length, Integer.MAX_VALUE}) {
            for (int needle : new int[] {':', fill, 0, 0x13a, 0x4e00, 0xffff}) {
              int expected = -1;
              for (int i = Math.max(0, start); i < length; ++i) {
                if (data[i] == needle) {
                  expected = i;
                  break;
                }
              }
              int actual = $noinline$search(text, needle, start);
              if (expected != actual) {
                throw new AssertionError("length=" + length + " start=" + start
                    + " needle=" + needle + " expected=" + expected + " actual=" + actual);
              }
            }
          }
        }
      }
    }
    String pair = "a\ud83d\ude80b";
    if ($noinline$search(pair, 0x1f680, 0) != 1 || $noinline$search(pair, 0x1f680, 2) != -1) {
      throw new AssertionError("supplementary code point");
    }
  }
}
