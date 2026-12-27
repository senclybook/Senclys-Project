"""Exercise the observer timeline with no Java runtime, OpenGL or encoder."""
from pathlib import Path
import importlib.util
import sys
import unittest
from unittest.mock import patch

script = Path(__file__).parent / "art/white_orange/patrol/film.py"
spec = importlib.util.spec_from_file_location("field_film", script)
film = importlib.util.module_from_spec(spec)
with patch.dict(sys.modules, {spec.name:film}):
    spec.loader.exec_module(film)


class PatrolTest(unittest.TestCase):
    def test_time_resampling_never_invents_a_render(self):
        frames = [film.Frame(9000+t,i) for i,t in enumerate((0,33,98,345,520,700,968))]
        output = film.sample(frames)
        self.assertEqual(len(output),24)
        self.assertEqual(output[0],frames[0])
        self.assertEqual(output[-1],frames[-1])
        self.assertLessEqual(set(output),set(frames))
        for i,f in enumerate(output):
            expected = min(frames,key=lambda a:abs(a.time_ms-9000-i*1000/24))
            self.assertEqual(f,expected)
        self.assertEqual(film.sample(frames,start=9010,length=0.1), [frames[0]])

    def test_bad_records_cannot_be_published(self):
        role = "role\t1\t3\t19\n"
        shot = "shot\t2\t1\t40\t-4\t1\t3\n"
        for bad in (shot,role+shot+shot,role+shot.replace("-4","NaN"),
                    role+shot.replace("\t1\t40","\t5\t40"),role+shot+role,
                    "frame\t1\tarrival\t2\t50\t-1\n","frame\t1\tvolley\t1\t-1\t2\n",
                    role+"frame\t3\tunknown\t1\t-1\t3\n"):
            with self.subTest(bad=bad),self.assertRaises(ValueError):
                film.timeline(bad)

    def test_synchronous_firing_is_unique_per_turret_and_tick(self):
        record = ("frame\t1\tarrival\t1\t0\t-1\nrole\t4\t2\t42\nframe\t5\tline\t2\t-1\t2\n"
                  "role\t6\t3\t44\nshot\t7\t0\t45\t1\t1\t4\nshot\t7\t1\t45\t3\t2\t0\n"
                  "frame\t8\tvolley\t3\t-1\t3\nrole\t9\t2\t68\n")
        views,roles,fired = film.timeline(record)
        self.assertEqual(roles,[2,3,2])
        self.assertEqual(fired,{(0,45):7,(1,45):7})
        self.assertEqual(views["volley"],[film.Frame(8,3)])

    def test_cut_follows_measured_burst_and_keeps_power_up(self):
        def view(t0,n):
            return [film.Frame(t0+i*50,t0+i) for i in range(n)]
        views = {"arrival":view(0,176),"line":view(18000,95),"volley":view(27000,360)}
        shots = {(i,800+i):42400+i*20 for i in range(4)}
        clips = film.cut(views,shots)
        self.assertEqual(set(clips),{"arrival","patrol"})
        combined = clips["patrol"]
        self.assertIn(combined[0],views["line"])
        self.assertIn(combined[-1],views["volley"])
        self.assertTrue(any(abs(f.time_ms-42400)<50 for f in combined))
        self.assertEqual(sorted(combined,key=lambda f:f.id),combined)
        self.assertTrue(set(combined)<=set(views["line"]+views["volley"]))


if __name__=="__main__":
    unittest.main()
