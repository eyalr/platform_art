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
  /// CHECK-START-ARM64: int Main.$noinline$countEqual(int[], int) loop_optimization (after)
  /// CHECK-IF: not hasIsaFeature("sve")
  ///   CHECK-DAG: VecLoad loop:<<Loop:B\d+>>
  ///   CHECK-DAG: VecCompare loop:<<Loop>>
  ///   CHECK-DAG: VecAdd loop:<<Loop>>
  ///   CHECK-DAG: VecReduce
  /// CHECK-FI:
  //
  /// CHECK-START-ARM64: int Main.$noinline$countEqual(int[], int) disassembly (after)
  /// CHECK-IF: not hasIsaFeature("sve")
  ///   CHECK-DAG: cmeq {{v\d+}}.4s,
  ///   CHECK-DAG: neg {{v\d+}}.4s,
  /// CHECK-FI:
  private static int $noinline$countEqual(int[] values, int delimiter) {
    int count = 0;
    for (int i = 0; i < values.length; ++i) {
      count += values[i] == delimiter ? 1 : 0;
    }
    return count;
  }

  /// CHECK-START-ARM64: int Main.$noinline$countNotEqual(int[], int) loop_optimization (after)
  /// CHECK-IF: not hasIsaFeature("sve")
  ///   CHECK-DAG: VecCompare loop:<<Loop:B\d+>>
  ///   CHECK-DAG: VecAdd loop:<<Loop>>
  ///   CHECK-DAG: VecReduce
  /// CHECK-FI:
  private static int $noinline$countNotEqual(int[] values, int delimiter) {
    int count = 7;
    for (int i = 0; i < values.length; ++i) {
      count += values[i] != delimiter ? 1 : 0;
    }
    return count;
  }

  /// CHECK-START-ARM64: int Main.$noinline$countDigits(int[]) loop_optimization (after)
  /// CHECK-IF: not hasIsaFeature("sve")
  ///   CHECK-DAG: VecCompare loop:<<Loop:B\d+>>
  ///   CHECK-DAG: VecCompare loop:<<Loop>>
  ///   CHECK-DAG: VecAnd loop:<<Loop>>
  ///   CHECK-DAG: VecAdd loop:<<Loop>>
  ///   CHECK-DAG: VecReduce
  /// CHECK-FI:
  private static int $noinline$countDigits(int[] values) {
    int count = 0;
    for (int i = 0; i < values.length; ++i) {
      int value = values[i];
      count += ((value >= '0') & (value <= '9')) ? 1 : 0;
    }
    return count;
  }

  /// CHECK-START-ARM64: int Main.$noinline$countNonDigits(int[]) loop_optimization (after)
  /// CHECK-IF: not hasIsaFeature("sve")
  ///   CHECK-DAG: VecCompare loop:<<Loop:B\d+>>
  ///   CHECK-DAG: VecAnd loop:<<Loop>>
  ///   CHECK-DAG: VecAdd loop:<<Loop>>
  ///   CHECK-DAG: VecReduce
  /// CHECK-FI:
  private static int $noinline$countNonDigits(int[] values) {
    int count = 0;
    for (int i = 0; i < values.length; ++i) {
      int value = values[i];
      boolean isDigit = (value >= '0') & (value <= '9');
      count += !isDigit ? 1 : 0;
    }
    return count;
  }

  /// CHECK-START-ARM64: int Main.$noinline$countByteEqual(byte[], int) loop_optimization (after)
  /// CHECK-IF: not hasIsaFeature("sve")
  ///   CHECK-DAG: VecLoad loop:<<Loop:B\d+>>
  ///   CHECK-DAG: VecCnv loop:<<Loop>>
  ///   CHECK-DAG: VecCompare loop:<<Loop>>
  ///   CHECK-DAG: VecAdd loop:<<Loop>>
  ///   CHECK-DAG: VecReduce
  /// CHECK-FI:
  //
  /// CHECK-START-ARM64: int Main.$noinline$countByteEqual(byte[], int) disassembly (after)
  /// CHECK-IF: not hasIsaFeature("sve")
  ///   CHECK-DAG: ldr {{s\d+}},
  ///   CHECK-DAG: {{sxtl|sshll}} {{v\d+}}.8h, {{v\d+}}.8b
  ///   CHECK-DAG: {{sxtl|sshll}} {{v\d+}}.4s, {{v\d+}}.4h
  /// CHECK-FI:
  private static int $noinline$countByteEqual(byte[] values, int delimiter) {
    int count = 0;
    for (int i = 0; i < values.length; ++i) {
      count += values[i] == delimiter ? 1 : 0;
    }
    return count;
  }

  /// CHECK-START-ARM64: int Main.$noinline$countByteRange(byte[], byte, byte) loop_optimization (after)
  /// CHECK-IF: not hasIsaFeature("sve")
  ///   CHECK-DAG: VecCnv loop:<<Loop:B\d+>>
  ///   CHECK-DAG: VecCompare loop:<<Loop>>
  ///   CHECK-DAG: VecCompare loop:<<Loop>>
  ///   CHECK-DAG: VecAnd loop:<<Loop>>
  ///   CHECK-DAG: VecAdd loop:<<Loop>>
  ///   CHECK-DAG: VecReduce
  /// CHECK-FI:
  private static int $noinline$countByteRange(byte[] values, byte low, byte high) {
    int count = 0;
    for (int i = 0; i < values.length; ++i) {
      int value = values[i];
      count += ((value >= low) & (value <= high)) ? 1 : 0;
    }
    return count;
  }

  /// CHECK-START-ARM64: int Main.$noinline$countCharNotEqual(char[], int, int) loop_optimization (after)
  /// CHECK-IF: not hasIsaFeature("sve")
  ///   CHECK-DAG: VecLoad loop:<<Loop:B\d+>>
  ///   CHECK-DAG: VecCnv loop:<<Loop>>
  ///   CHECK-DAG: VecCompare loop:<<Loop>>
  ///   CHECK-DAG: VecAdd loop:<<Loop>>
  ///   CHECK-DAG: VecReduce
  /// CHECK-FI:
  //
  /// CHECK-START-ARM64: int Main.$noinline$countCharNotEqual(char[], int, int) disassembly (after)
  /// CHECK-IF: not hasIsaFeature("sve")
  ///   CHECK-DAG: ldr {{d\d+}},
  ///   CHECK-DAG: {{uxtl|ushll}} {{v\d+}}.4s, {{v\d+}}.4h
  /// CHECK-FI:
  private static int $noinline$countCharNotEqual(char[] values, int delimiter, int count) {
    for (int i = 0; i < values.length; ++i) {
      count += values[i] != delimiter ? 1 : 0;
    }
    return count;
  }

  /// CHECK-START-ARM64: int Main.$noinline$countCharRange(char[], char, char) loop_optimization (after)
  /// CHECK-IF: not hasIsaFeature("sve")
  ///   CHECK-DAG: VecCnv loop:<<Loop:B\d+>>
  ///   CHECK-DAG: VecCompare loop:<<Loop>>
  ///   CHECK-DAG: VecCompare loop:<<Loop>>
  ///   CHECK-DAG: VecAnd loop:<<Loop>>
  ///   CHECK-DAG: VecAdd loop:<<Loop>>
  ///   CHECK-DAG: VecReduce
  /// CHECK-FI:
  private static int $noinline$countCharRange(char[] values, char low, char high) {
    int count = 0;
    for (int i = 0; i < values.length; ++i) {
      int value = values[i];
      count += ((value >= low) & (value <= high)) ? 1 : 0;
    }
    return count;
  }

  private static void testNarrowArrayCounts() {
    byte[] bytes = {-128, -127, -1, 0, 1, 47, 48, 57, 58, 127};
    char[] chars = {0, 1, 47, 48, 57, 58, 0x7fff, 0x8000, 0xfffe, 0xffff};
    int[] delimiters = {-129, -128, -1, 0, 48, 127, 128, 255, 0x8000, 0xffff, 0x10000};
    int seed = Integer.MAX_VALUE - 3;
    for (int size : new int[] {0, 1, 3, 4, 5, 16, 17, 129, 262149}) {
      byte[] byteValues = new byte[size];
      char[] charValues = new char[size];
      int byteRange = 0;
      int charRange = 0;
      for (int i = 0; i < size; ++i) {
        byte b = bytes[i % bytes.length];
        char c = chars[i % chars.length];
        byteValues[i] = b;
        charValues[i] = c;
        if (b >= -127 && b <= 1) {
          ++byteRange;
        }
        if (c >= 0x7fff && c <= 0xfffe) {
          ++charRange;
        }
      }
      expect(byteRange, $noinline$countByteRange(byteValues, (byte) -127, (byte) 1));
      expect(charRange, $noinline$countCharRange(charValues, (char) 0x7fff, (char) 0xfffe));
      for (int delimiter : delimiters) {
        int byteMatches = 0;
        int charMismatches = 0;
        for (int i = 0; i < size; ++i) {
          if (byteValues[i] == delimiter) {
            ++byteMatches;
          }
          if (charValues[i] != delimiter) {
            ++charMismatches;
          }
        }
        expect(byteMatches, $noinline$countByteEqual(byteValues, delimiter));
        expect(seed + charMismatches, $noinline$countCharNotEqual(charValues, delimiter, seed));
      }
    }
  }

  public static void main(String[] args) {
    testNarrowArrayCounts();
    int[] input = {Integer.MIN_VALUE, -1, '0' - 1, '0', '4', '9', '9' + 1, Integer.MAX_VALUE};
    // Include empty loops, short loops, full vectors and incomplete vectors.
    for (int size : new int[] {0, 1, 3, 4, 5, 16, 17, 129}) {
      int[] values = new int[size];
      int digits = 0;
      for (int i = 0; i < size; ++i) {
        int value = input[i % input.length];
        values[i] = value;
        if (value >= '0' && value <= '9') {
          ++digits;
        }
      }
      expect(digits, $noinline$countDigits(values));
      expect(size - digits, $noinline$countNonDigits(values));
      for (int delimiter : input) {
        int matches = 0;
        for (int value : values) {
          if (value == delimiter) {
            ++matches;
          }
        }
        expect(matches, $noinline$countEqual(values, delimiter));
        expect(7 + size - matches, $noinline$countNotEqual(values, delimiter));
      }
    }
  }

  private static void expect(int expected, int actual) {
    if (expected != actual) {
      throw new AssertionError("expected " + expected + ", got " + actual);
    }
  }
}
