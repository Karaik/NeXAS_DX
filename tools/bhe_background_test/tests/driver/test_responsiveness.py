"""No game is started. The Windows job contract is checked with a sleeping test child."""
import io
import os
from pathlib import Path
import subprocess
import sys
import time
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[3]))

from bhe_background_test.host.responsiveness import (DesktopHealth, PreviewBudget, Progress,
                                                  blocks, limited_io, RATE)


class GpuAdmissionTests(unittest.TestCase):
    def test_unreaped_probe_stops_admission_without_another_query(self):
        from bhe_background_test.host import responsiveness as monitor
        with patch.object(subprocess, "Popen") as start:
            probe = start.return_value
            probe.wait.side_effect = subprocess.TimeoutExpired("probe", 10)
            with self.assertRaisesRegex(RuntimeError, "Game launch cancelled"):
                monitor.wait_for_gpu(Path(__file__).with_name("absent-stop"), self.fail)
            start.assert_called_once()
            probe.kill.assert_called_once()
            self.assertEqual([c.kwargs["timeout"] for c in probe.wait.call_args_list], [10, 2])
            probe.stdout.read.assert_not_called()
            probe.stdout.close.assert_called_once()

    def test_completed_probe_reads_the_single_gpu_after_exit(self):
        from bhe_background_test.host import responsiveness as monitor
        with patch.object(subprocess, "Popen") as start:
            probe = start.return_value
            probe.wait.return_value = 0
            probe.stdout = io.BytesIO(b"32, 0, 4456\r\n")
            self.assertEqual((32, 0, 4456), monitor._nvidia_load())
            probe.wait.assert_called_once_with(timeout=10)
            self.assertTrue(probe.stdout.closed)
            probe.kill.assert_not_called()

    def test_busy_encoder_or_small_memory_restarts_quiet_window(self):
        from bhe_background_test.host import responsiveness as monitor
        quiet = (40, 3, 4100)
        sequence = [quiet, (50, 92, 4200), quiet, (50, 2, 2000), quiet, quiet, quiet]
        samples = []
        with (patch.object(monitor, '_nvidia_load', side_effect=sequence),
              patch.object(monitor, '_system_cpu', return_value=33), patch.object(time, 'sleep')):
            result = monitor.wait_for_gpu(Path(__file__).with_name('absent-stop'), samples.append)
        self.assertEqual((7, 3), (result['count'], result['consecutive']))
        self.assertEqual(result, samples[-1])

    def test_cpu_load_can_outlast_the_gpu_job(self):
        from bhe_background_test.host import responsiveness as monitor
        samples = []
        with (patch.object(monitor, '_nvidia_load', return_value=(8, 0, 3600)),
              patch.object(monitor, '_system_cpu', side_effect=[60, 79, 97, 52, 63, 80]),
              patch.object(time, 'sleep')):
            result = monitor.wait_for_gpu(Path(__file__).with_name('absent-stop'), samples.append)
        self.assertEqual((6, 3, 80), (result['count'], result['consecutive'], result['systemCpu']))
        self.assertEqual([1, 2, 1, 2, 3], [sample['consecutive'] for sample in samples])

    def test_timed_out_query_never_counts_as_idle_and_restarts_the_window(self):
        from bhe_background_test.host import responsiveness as monitor
        quiet = (25, 1, 4150)
        sequence = [quiet, quiet, subprocess.TimeoutExpired("probe", 10), quiet, quiet, quiet]
        samples = []
        with (patch.object(monitor, '_nvidia_load', side_effect=sequence),
              patch.object(monitor, '_system_cpu', return_value=34), patch.object(time, 'sleep')):
            result = monitor.wait_for_gpu(Path(__file__).with_name('absent-stop'), samples.append)
        self.assertEqual((6, 3), (result['count'], result['consecutive']))
        self.assertEqual('TimeoutExpired', samples[2]['probeError'])
        self.assertEqual([1, 2, 0, 1, 2, 3], [sample['consecutive'] for sample in samples])

    def test_repeated_probe_failure_does_not_authorize_process_creation(self):
        from bhe_background_test.host import responsiveness as monitor
        with (patch.object(monitor, '_nvidia_load', side_effect=subprocess.TimeoutExpired("probe", 10)) as probe,
              patch.object(time, 'sleep'), self.assertRaises(subprocess.TimeoutExpired)):
            monitor.wait_for_gpu(Path(__file__).with_name('absent-stop'), lambda sample: None)
        self.assertEqual(3, probe.call_count)

    def test_stop_precedes_any_query(self):
        from bhe_background_test.host import responsiveness as monitor
        with patch.object(monitor, '_nvidia_load') as probe, self.assertRaises(InterruptedError):
            monitor.wait_for_gpu(Path(__file__), self.fail)
        probe.assert_not_called()


class MenuProgressTests(unittest.TestCase):
    def test_recorded_stall_is_caught_before_resetting_the_deadline(self):
        progress = Progress(0)
        progress.status(2.73, 2)
        progress.status(3.73, 52)
        with self.assertRaisesRegex(TimeoutError, "progress"):
            progress.status(9.97, 103)
        with self.assertRaises(TimeoutError):
            progress.check(61.99)

    def test_missing_first_report_and_duplicate_samples(self):
        progress = Progress(5)
        progress.check(14.99)
        with self.assertRaisesRegex(TimeoutError, "first"):
            progress.check(15)
        progress = Progress(0)
        progress.status(2, 1)
        progress.status(4, 1)
        with self.assertRaisesRegex(TimeoutError, "progress"):
            progress.check(6)

    def test_only_a_proven_load_phase_can_span_a_normal_pulse_gap(self):
        progress = Progress(0)
        progress.status(1, 200, loading=True)
        progress.status(6, 201)
        with self.assertRaises(TimeoutError):
            progress.check(10)
        loading = Progress(0)
        loading.status(1, 200, loading=True)
        loading.status(6, 200, loading=True)
        with self.assertRaises(TimeoutError):
            loading.status(11, 201, loading=True)
        desktop = DesktopHealth(0)
        with self.assertRaises(TimeoutError):
            desktop.check(1)

    def test_stage_load_starts_inside_a_periodic_poll_and_never_renews_itself(self):
        budget = PreviewBudget()
        budget.allow_load_gap = budget.started = True
        budget.progress = Progress(0)
        budget.progress.status(1, 448)
        def observe(t, **event):
            with patch.object(time, "monotonic", return_value=t):
                budget.observe(event)
        observe(1.40, type="background_hell_stage", stage="hell_stage_focus")
        self.assertEqual(5, budget.progress.deadline)
        observe(1.40, type="background_hell_stage", stage="hell_wait_battle")
        observe(2, type="background_stage_load", entry=1000, loaded=True)
        observe(9, type="background_stage_load", entry=1000, loaded=True)
        self.assertEqual(11, budget.progress.deadline)
        observe(9.2, type="background_status", stage="stage_battle", foregroundSamples=450)
        self.assertEqual(13.2, budget.progress.deadline)
        with self.assertRaises(TimeoutError):
            observe(13.2, type="background_hell_stage", stage="stage_return")

    def test_preview_and_unrelated_events_cannot_extend_the_deadline(self):
        budget = PreviewBudget()
        budget.started = True
        budget.progress = Progress(0)
        budget.progress.status(1, 1)
        with patch.object(time, "monotonic", return_value=2):
            budget.observe(dict(type="background_hell_stage", stage="hell_wait_battle"))
            budget.allow_load_gap = True
            budget.observe(dict(type="background_stage_load", entry=1000, loaded=False))
            budget.observe(dict(type="background_audio_buffer"))
        self.assertEqual(5, budget.progress.deadline)

    def test_a_long_native_weapon_can_remain_healthy(self):
        progress = Progress(1)
        for i in range(120):
            progress.status(3 + 1.33 * i, 40 + i * 7)
        self.assertAlmostEqual(progress.max_gap, 1.33)
        progress.check(164)

    def test_preflight_and_sustained_desktop_pressure(self):
        desktop = DesktopHealth(0)
        for i in range(1, 21):
            desktop.update(i / 4, .005, 10, 32768)
        desktop.check(5.1)
        with self.assertRaisesRegex(TimeoutError, "desktop"):
            desktop.check(6.5)
        for slow, cpu, memory, reason in ((.22, 7, 32000, "desktop"), (.004, 96, 32000, "CPU"),
                                          (.003, 5, 1200, "memory")):
            health = DesktopHealth(0)
            for i in range(1, 13):
                health.update(i / 4, slow, cpu, memory)
            with self.assertRaisesRegex(TimeoutError, reason):
                health.check(3)
            # Recovery between two host polls cannot erase an alarm.
            health.update(3.25, .003, 5, 32000)
            with self.assertRaises(TimeoutError):
                health.check(3.25)

    def test_power_transition_is_latched_without_requiring_a_battery(self):
        for power in (True, False, None):
            desktop = DesktopHealth(0)
            for i, sample in enumerate([power, None, power], 1):
                desktop.update(i * .25, .005, 9, 32000, sample)
            desktop.check(.9)
            if power is not None:
                desktop.update(1, .005, 9, 32000, not power)
                desktop.update(1.25, .005, 9, 32000, power)
                with self.assertRaisesRegex(TimeoutError, 'Power source'):
                    desktop.check(1.25)

    def test_desktop_probe_cannot_hide_a_scheduler_gap(self):
        desktop = DesktopHealth(0)
        desktop.update(.2, .002, 2, 21000)
        desktop.update(1.7, .001, 3, 21000)
        with self.assertRaisesRegex(TimeoutError, "desktop"):
            desktop.check(1.71)

    def test_transient_cpu_spike_does_not_stop_healthy_display(self):
        health = DesktopHealth(0)
        for i in range(1, 20):
            health.update(i / 4, .25 if i == 2 else .003, 96 if i % 2 == 0 else 8, 32000)
        health.check(4.76)

    def test_io_limit_counts_reads_and_writes_and_never_uses_a_previous_idle_period(self):
        data = bytes(1024 * 1024 + 123)
        for writes in (False, True):
            with patch('bhe_background_test.host.responsiveness.time.sleep') as wait, \
                    patch('bhe_background_test.host.responsiveness.time.monotonic', return_value=123):
                with limited_io():
                    chunks = list(blocks(io.BytesIO(data), copying=writes))
                self.assertEqual(b''.join(chunks), data)
                self.assertGreaterEqual(len(chunks), 2)
                self.assertAlmostEqual(sum(c.args[0] for c in wait.call_args_list),
                                       len(data) * (2 if writes else 1) / RATE)
                self.assertEqual(list(blocks(io.BytesIO(b'abc'))), [b'abc'])
                self.assertEqual(wait.call_count, len(chunks))

    def test_incomplete_guards_and_late_completion_cannot_bypass_pause(self):
        guard = PreviewBudget()
        with self.assertRaises(RuntimeError):
            guard.arm()
        guard.verified = True
        with self.assertRaises(RuntimeError):
            guard.arm()
        guard.ready.set()
        guard.arm()
        guard.observe(dict(type='background_status', foregroundSamples=3, renderedLoopCount=10))
        self.assertEqual(guard.snapshot()['renderedLoopCount'], 10)
        guard.progress.deadline = time.monotonic() - .1
        with self.assertRaises(TimeoutError):
            guard.observe(dict(type='background_complete'))
        self.assertFalse(guard.completed)

    @unittest.skipUnless(os.name == "nt", "Windows job object")
    def test_rate_and_priority_are_verified_on_our_child_only(self):
        with subprocess.Popen([sys.executable, "-B", "-c", "import time;time.sleep(6)"],
                              creationflags=subprocess.CREATE_NO_WINDOW) as child:
            try:
                guard = PreviewBudget()
                try:
                    guard.limit(int(child._handle))
                    settings = guard.snapshot()
                    self.assertTrue(settings['belowNormal'])
                    self.assertEqual(settings['cpuPercentLimit'], 4)
                    self.assertTrue(settings['jobVerified'])
                    self.assertTrue(settings['exitOnJobClose'])
                    self.assertIsNone(child.poll())
                finally:
                    guard.close()
                # Simulate the launcher disappearing, with no explicit TerminateProcess.
                self.assertIsNotNone(child.wait(timeout=2))
            finally:
                if child.poll() is None:
                    child.terminate()


if __name__ == '__main__':
    unittest.main()
