package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import com.neuronrobotics.manifold3d.CSGManifold3d;

public class LoftTestArtifactsTest {
	@Test
	public void suiteOutputsShareOneDirectoryAndKeepTestNames() {
		Path first = LoftTestArtifacts.output("LoftTestArtifactsTest/firstCase/variant=1");
		Path second = LoftTestArtifacts.output("LoftTestArtifactsTest/secondCase/variant=1");
		Path third = LoftTestArtifacts.output("LoftTestArtifactsTest/firstCase/variant=2");
		assertEquals(first.getParent(), second.getParent());
		assertEquals(first.getParent(), third.getParent());
		assertEquals(LoftTestArtifacts.ROOT.resolve("results/LoftTestArtifactsTest"), first.getParent());
		assertEquals("firstCase--variant=1.3mf", first.getFileName().toString());
		assertFalse(first.equals(second));
		assertFalse(first.equals(third));
		for (String label : new String[]{"suite", "suite/test/nested/variant", "suite/test--variant/other",
				"suite/../variant", "/suite/test/variant"}) {
			boolean rejected = false;
			try {
				LoftTestArtifacts.output(label);
			} catch (AssertionError expected) {
				rejected = true;
			}
			assertTrue("Ambiguous or unsafe labels must fail", rejected);
		}
	}

	@Test
	public void beginningOneCasePreservesOtherCasesAndNotes() throws Exception {
		String label = "LoftTestArtifactsTest/flatLayoutCleanup";
		Path stale = LoftTestArtifacts.output(label + "/stale");
		Path sibling = LoftTestArtifacts.output(label + "Sibling/keep");
		Path note = stale.resolveSibling("flatLayoutCleanup--notes.txt");
		Path directory = stale.resolveSibling("flatLayoutCleanup--directory.3mf");
		Files.createDirectories(stale.getParent());
		Files.write(stale, new byte[]{1});
		Files.write(sibling, new byte[]{2});
		Files.write(note, new byte[]{3});
		Files.createDirectory(directory);
		try {
			LoftTestArtifacts.beginCase(label);
			assertFalse(Files.exists(stale));
			assertTrue(Files.exists(sibling));
			assertTrue(Files.exists(note));
			assertTrue(Files.isDirectory(directory));
		} finally {
			Files.deleteIfExists(stale);
			Files.deleteIfExists(sibling);
			Files.deleteIfExists(note);
			Files.deleteIfExists(directory);
		}
	}

	@Test
	public void defaultWrapperFollowsThePublicLoftMode() throws Throwable {
		String label = "LoftTestArtifactsTest/defaultWrapperFollowsThePublicLoftMode";
		LoftTestArtifacts.beginCase(label);
		Polygon first = LoftTestArtifacts.profile("square4");
		Polygon second = first.transformed(new Transform().translateZ(3));
		CSG expected = Loft.polygons(first, second);
		CSG actual = LoftTestArtifacts.loft(label + "/default", first, second);
		assertTrue("Inspection output must use the public API's default mode",
				Arrays.equals(expected.getVertices(), actual.getVertices()));
		assertTrue(Arrays.equals(expected.getTriangles(), actual.getTriangles()));
	}

	@Test
	public void exactCoordinatesAndCollinearSamplingArePreserved() throws Exception {
		Polygon dense = LoftTestArtifacts.profile("dense-edge104");
		assertEquals(104, dense.getPoints().size());
		assertEquals(0.00004, dense.getPoints().get(1).x, 0);
		assertEquals(0.004, dense.getPoints().get(100).x, 0);
		assertEquals(8, LoftTestArtifacts.profile("square-subdivided8").getPoints().size());
		for (int count : new int[]{12, 20, 96, 128, 256, 1024})
			assertEquals(count, LoftTestArtifacts.profile("oval" + count).getPoints().size());
		assertEquals(4, LoftTestArtifacts.profile("square4").getPoints().get(2).y, 0);
	}

	@Test
	public void editsAreReadFreshAndSourcesAreNeverWritten() throws Exception {
		Path source = temporarySvg();
		try {
			byte[] original = Files.readAllBytes(LoftTestArtifacts.ROOT.resolve("profiles/square4.svg"));
			Files.write(source, original);
			Polygon before = LoftTestArtifacts.profile(source);
			assertTrue(Arrays.equals(original, Files.readAllBytes(source)));
			byte[] edited = new String(original, StandardCharsets.UTF_8).replace("4,-4", "5,-4")
					.getBytes(StandardCharsets.UTF_8);
			assertFalse(Arrays.equals(original, edited));
			Files.write(source, edited);
			Polygon after = LoftTestArtifacts.profile(source);
			assertEquals(4, before.getPoints().get(2).x, 0);
			assertEquals(5, after.getPoints().get(2).x, 0);
			assertTrue(Arrays.equals(edited, Files.readAllBytes(source)));
		} finally {
			Files.deleteIfExists(source);
		}
	}

	@Test
	public void missingMalformedAndUnsupportedFixturesFailWithoutFallback() throws Exception {
		Path source = temporarySvg();
		try {
			Files.delete(source);
			expectLoadFailure(source);
			for (String content : new String[]{"not xml", svg("0,0 1,0 0", ""), svg("0,0 1,0 NaN,1", ""),
					svg("0,,0 1,0 0,1", ""), svg("0,0 1,0 0,1,", ""), svg("0,0 1,0 1e309,1", ""),
					svg("0,0 1,0 0,1", " transform=\"translate(1)\""),
					svg("0,0 1,0 0,1", "").replace("</svg>", "<path d=\"M0 0L1 1\"/></svg>"),
					svg("0,0 1,0 0,1", "").replace("id=\"profile\"", "id=\"other\""),
					svg("0,0 1,0 0,1", "").replace("</svg>", "<polygon id=\"profile\" points=\"0,0 1,0 0,1\"/></svg>"),
					svg("0,0 1,0 0,1", " style=\"display:none\""),
					svg("0,0 1,0 0,1", "").replace("<svg ", "<svg transform=\"scale(2)\" ")}) {
				byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
				Files.write(source, bytes);
				expectLoadFailure(source);
				assertTrue(Arrays.equals(bytes, Files.readAllBytes(source)));
			}
		} finally {
			Files.deleteIfExists(source);
		}
	}

	@Test
	public void nativeExportRoundTripsWithoutChangingTheTestedMeshOrSource() throws Throwable {
		String label = "LoftTestArtifactsTest/nativeExportRoundTripsWithoutChangingTheTestedMeshOrSource/default";
		LoftTestArtifacts.beginCase("LoftTestArtifactsTest/nativeExportRoundTripsWithoutChangingTheTestedMeshOrSource");
		Path source = LoftTestArtifacts.ROOT.resolve("profiles/square4.svg");
		byte[] bytes = Files.readAllBytes(source);
		Polygon bottom = LoftTestArtifacts.profile("square4");
		CSG mesh = Loft.polygons(bottom, bottom.transformed(new Transform().translateZ(3)));
		double[] vertices = mesh.getVertices().clone();
		long[] triangles = mesh.getTriangles().clone();
		double volume = mesh.getVolume(), area = mesh.getSurfaceArea();
		LoftTestArtifacts.export(label, mesh);
		Path output = LoftTestArtifacts.output(label);
		assertTrue(Files.size(output) > 0);
		assertTrue(Arrays.equals(vertices, mesh.getVertices()));
		assertTrue(Arrays.equals(triangles, mesh.getTriangles()));
		assertEquals(volume, mesh.getVolume(), 0);
		assertEquals(area, mesh.getSurfaceArea(), 0);
		assertTrue(Arrays.equals(bytes, Files.readAllBytes(source)));
		CSGManifold3d importer = new CSGManifold3d();
		try {
			List<CSG> loaded = importer.from3MF(output);
			assertEquals(1, loaded.size());
			assertEquals(48, importer.calculateAreaAndSurfaceArea(loaded.get(0)).getVolume(), 1e-6);
		} finally {
			importer.close();
		}
	}

	@Test
	public void rejectedLoftAndMalformedSourceRemoveOnlyTheirStaleMeshes() throws Throwable {
		String caseLabel = "LoftTestArtifactsTest/rejectedLoftAndMalformedSourceRemoveOnlyTheirStaleMeshes";
		String label = caseLabel + "/rejected";
		Path output = LoftTestArtifacts.output(label);
		Files.createDirectories(output.getParent());
		Files.write(output, new byte[]{1});
		Polygon square = LoftTestArtifacts.profile("square4");
		try {
			LoftTestArtifacts.loft(label, square, square);
			fail("Expected coplanar rejection");
		} catch (IllegalArgumentException expected) {
		}
		assertFalse(Files.exists(output));
		Files.write(output, new byte[]{1});
		Path source = temporarySvg();
		try {
			Files.write(source, "invalid".getBytes(StandardCharsets.UTF_8));
			LoftTestArtifacts.beginCase(caseLabel);
			expectLoadFailure(source);
			assertFalse(Files.exists(output));
			assertEquals("invalid", new String(Files.readAllBytes(source), StandardCharsets.UTF_8));
		} finally {
			Files.deleteIfExists(source);
		}
	}

	@Test
	public void whitespaceAndExponentCoordinatesRemainDoublePrecision() throws Exception {
		Path source = temporarySvg();
		try {
			Files.write(source, svg("0 0, +1.0000000000000002e0 ,0  0,-.00004", "").getBytes(StandardCharsets.UTF_8));
			Polygon polygon = LoftTestArtifacts.profile(source);
			assertEquals(1.0000000000000002, polygon.getPoints().get(1).x, 0);
			assertEquals(0.00004, polygon.getPoints().get(2).y, 0);
		} finally {
			Files.deleteIfExists(source);
		}
	}

	@Test
	public void exportErrorsCannotMasqueradeAsLoftRejections() throws Throwable {
		String label = "LoftTestArtifactsTest/exportErrorsCannotMasqueradeAsLoftRejections/default";
		Path output = LoftTestArtifacts.output(label);
		Files.createDirectories(output.getParent());
		Files.write(output, new byte[]{1});
		boolean failed = false;
		try {
			LoftTestArtifacts.export(label, new CSG());
		} catch (AssertionError expected) {
			failed = true;
		}
		assertTrue("Export must fail independently of contour rejection", failed);
		assertFalse(Files.exists(output));
	}

	private static Path temporarySvg() throws Exception {
		Path directory = Paths.get("build", "loft-fixture-tests");
		Files.createDirectories(directory);
		return Files.createTempFile(directory, "edited-", ".svg");
	}

	private static String svg(String points, String attributes) {
		return "<svg xmlns=\"http://www.w3.org/2000/svg\"><polygon id=\"profile\" points=\"" + points + "\""
				+ attributes + "/></svg>";
	}

	private static void expectLoadFailure(Path source) throws Exception {
		boolean rejected = false;
		try {
			LoftTestArtifacts.profile(source);
		} catch (AssertionError expected) {
			rejected = true;
		}
		assertTrue("Missing/invalid SVG must fail, never fall back", rejected);
	}
}
