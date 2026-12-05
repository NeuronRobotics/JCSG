package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.ColinearPointsException;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vector3d;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import com.neuronrobotics.manifold3d.CSGManifold3d;

/** Exact test-only SVG point lists; no simplification, transforms, paths, or source writes. */
public final class LoftTestArtifacts {
	static final Path ROOT = Paths.get("loft-test-cases");
	private LoftTestArtifacts() {
	}

	public static Polygon profile(String name) throws ColinearPointsException {
		safeLabel(name);
		return profile(ROOT.resolve("profiles").resolve(name + ".svg"));
	}

	/** Fresh-read constrained SVG; (x,-y) maps to model (x,y,0), in millimeters. */
	static Polygon profile(Path source) throws ColinearPointsException {
		try {
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			factory.setNamespaceAware(true);
			factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			Element root = factory.newDocumentBuilder().parse(source.toFile()).getDocumentElement();
			if (!"svg".equals(root.getLocalName()) || !"http://www.w3.org/2000/svg".equals(root.getNamespaceURI()))
				throw new IllegalArgumentException("Expected SVG root");
			NodeList elements = root.getElementsByTagName("*");
			Element polygon = null;
			checkAttributes(root, "xmlns width height viewBox");
			for (int i = 0; i < elements.getLength(); i++) {
				Element element = (Element) elements.item(i);
				String tag = element.getLocalName();
				if (element.getParentNode() != root)
					throw new IllegalArgumentException("Only root children supported");
				if ("polygon".equals(tag) && polygon == null) {
					checkAttributes(element, "id points fill stroke");
					if (!"profile".equals(element.getAttribute("id")))
						throw new IllegalArgumentException("Expected id=profile");
					polygon = element;
				} else if ("title".equals(tag) || "desc".equals(tag)) {
					checkAttributes(element, "");
				} else
					throw new IllegalArgumentException("Unsupported SVG content: " + tag);
			}
			if (polygon == null)
				throw new IllegalArgumentException("Missing profile polygon");
			String text = polygon.getAttribute("points").trim();
			String number = "[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?";
			String[] values = text.split("\\s*,\\s*|\\s+", -1);
			for (String value : values)
				if (!value.matches(number))
					throw new IllegalArgumentException("Unsupported coordinate: " + value);
			if (values.length < 6 || values.length % 2 != 0)
				throw new IllegalArgumentException("Expected coordinate pairs");
			List<Vector3d> points = new ArrayList<>();
			for (int i = 0; i < values.length; i += 2) {
				double x = Double.parseDouble(values[i]), y = -Double.parseDouble(values[i + 1]);
				if (!Double.isFinite(x) || !Double.isFinite(y))
					throw new IllegalArgumentException("Nonfinite coordinate");
				points.add(new Vector3d(x, y, 0));
			}
			return Polygon.fromPoints(points);
		} catch (Exception failure) {
			throw new AssertionError("Cannot load exact SVG fixture: " + source, failure);
		}
	}

	private static void checkAttributes(Element element, String allowed) {
		for (int i = 0; i < element.getAttributes().getLength(); i++) {
			String name = element.getAttributes().item(i).getNodeName();
			if (!(" " + allowed + " ").contains(" " + name + " "))
				throw new IllegalArgumentException("Unsupported SVG attribute: " + name);
		}
	}

	public static CSG loft(String label, Polygon first, Polygon second) throws Throwable {
		return generate(label, () -> Loft.polygons(first, second));
	}

	static CSG loft(String label, Polygon first, Polygon second, Loft.Mode mode) throws Throwable {
		return loft(label, first, second, mode, Loft.SearchOptions.DEFAULT);
	}

	static CSG loft(String label, Polygon first, Polygon second, Loft.Mode mode, Loft.SearchOptions options)
			throws Throwable {
		return generate(label, () -> Loft.polygons(first, second, mode, options));
	}

	private interface LoftOperation {
		CSG run() throws Throwable;
	}

	private static CSG generate(String label, LoftOperation operation) throws Throwable {
		Path output = output(label);
		clear(output);
		CSG solid;
		try {
			solid = operation.run();
		} catch (IllegalArgumentException rejection) {
			System.out.println("Rejected loft " + label + ": " + rejection.getMessage());
			throw rejection;
		}
		export(label, solid);
		return solid;
	}

	/** Clear only this explicitly named test case's generated meshes before reading its sources. */
	public static void beginCase(String label) {
		String[] parts = caseParts(label, 2);
		Path directory = ROOT.resolve("results").resolve(parts[0]);
		try {
			if (Files.exists(directory)) {
				try (java.nio.file.DirectoryStream<Path> files = Files.newDirectoryStream(directory,
						parts[1] + "--*.3mf")) {
					for (Path file : files)
						if (Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS))
							Files.delete(file);
				}
			}
		} catch (Exception failure) {
			throw new AssertionError("Cannot prepare case " + label, failure);
		}
	}

	static Path output(String label) {
		String[] parts = caseParts(label, 3);
		return ROOT.resolve("results").resolve(parts[0]).resolve(parts[1] + "--" + parts[2] + ".3mf");
	}

	private static String[] caseParts(String label, int count) {
		safeLabel(label);
		String[] parts = label.split("/");
		if (parts.length != count || !parts[0].matches("[A-Za-z_][A-Za-z0-9_]*")
				|| !parts[1].matches("[A-Za-z_][A-Za-z0-9_]*"))
			throw new AssertionError("Expected suite/test label and an optional single variant: " + label);
		return parts;
	}

	private static void safeLabel(String label) {
		if (!label.matches("[A-Za-z0-9_.=-]+(/[A-Za-z0-9_.=-]+)*") || label.contains(".."))
			throw new AssertionError("Unsafe case label: " + label);
	}

	private static void clear(Path output) {
		try {
			Files.createDirectories(output.getParent());
			Files.deleteIfExists(output);
		} catch (Exception failure) {
			throw new AssertionError("Cannot prepare " + output, failure);
		}
	}

	static void export(String label, CSG solid) {
		Path output = output(label);
		clear(output);
		try {
			CSGManifold3d exporter = new CSGManifold3d();
			try {
				exporter.to3MF(solid, output);
			} finally {
				exporter.close();
			}
		} catch (Throwable failure) {
			try {
				Files.deleteIfExists(output);
			} catch (Exception cleanup) {
				failure.addSuppressed(cleanup);
			}
			throw new AssertionError("Cannot export " + output, failure);
		}
	}
}
