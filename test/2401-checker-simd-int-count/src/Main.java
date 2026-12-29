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

  public static void main(String[] args) {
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
