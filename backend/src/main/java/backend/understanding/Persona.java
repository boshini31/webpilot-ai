package backend.understanding;

import java.util.List;

public record Persona(String name, String description, String goal, List<String> journeySteps) {
}