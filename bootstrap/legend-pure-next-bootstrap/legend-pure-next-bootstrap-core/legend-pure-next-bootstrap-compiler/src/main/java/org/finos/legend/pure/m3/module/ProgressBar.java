// ©2026 JP Morgan Chase & Co. All rights reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package org.finos.legend.pure.m3.module;

import java.io.PrintStream;

/**
 * The progress bar of a compile started by a CLI, drawn like Pure's {@code platform::pure::ui::progress}: a header, a bar
 * line and a status line redrawn in place. A compile inside a program has {@link #silent()}, which prints nothing.
 */
public final class ProgressBar
{
    private static final int WIDTH = 30;
    private static final int STATUS_WIDTH = 78;

    private final PrintStream out;
    private int total;
    private int done;

    private ProgressBar(PrintStream out)
    {
        this.out = out;
    }

    public static ProgressBar on(PrintStream out)
    {
        return new ProgressBar(out);
    }

    public static ProgressBar silent()
    {
        return new ProgressBar(null);
    }

    /** A new bar, of {@code total} steps, below {@code label}. */
    public void start(String label, int total)
    {
        this.total = total;
        this.done = 0;
        this.print(label + "\n\n\n\u001B[2A");
    }

    /** One more step, on {@code current}: drawn when the percentage changes. */
    public void tick(String current)
    {
        this.done++;
        if (this.out == null || this.total == 0)
        {
            return;
        }
        int percentage = this.done * 100 / this.total;
        if (this.done == 1 || this.done == this.total || percentage != (this.done - 1) * 100 / this.total)
        {
            int filled = this.done * WIDTH / this.total;
            String status = current.length() > STATUS_WIDTH ? "…" + current.substring(current.length() - STATUS_WIDTH + 1) : current;
            this.print("\r\u001B[K[" + "█".repeat(filled) + "░".repeat(WIDTH - filled) + "] " + percentage + "%  (" + this.done + "/" + this.total + ")"
                    + "\u001B[B\r\u001B[K  " + status + "\u001B[K\u001B[A\r");
        }
    }

    public void finish()
    {
        this.print("\u001B[B\r\u001B[K\u001B[B\r");
    }

    private void print(String text)
    {
        if (this.out != null)
        {
            this.out.print(text);
            this.out.flush();
        }
    }
}
