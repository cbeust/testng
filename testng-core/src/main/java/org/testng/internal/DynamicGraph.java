package org.testng.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;
import org.testng.IDynamicGraph;
import org.testng.IExecutionVisualiser;

/**
 * A graph of methods that tells which methods are free to run.
 *
 * <p>An edge from A to B means that A waits for B. Each edge has a weight, the ordinal of a {@link
 * org.testng.TestRunner.PriorityWeight}. Each node is ready, running or finished.
 */
public class DynamicGraph<T> implements IDynamicGraph<T> {

  private final Set<T> m_nodesReady = new LinkedHashSet<>();
  private final Set<T> m_nodesRunning = new LinkedHashSet<>();
  private final Set<T> m_nodesFinished = new LinkedHashSet<>();
  private final Edges<T> m_edges = new Edges<>();
  private Set<IExecutionVisualiser> visualisers = new HashSet<>();

  /** Adds a node to the graph, as ready to run. */
  @Override
  public boolean addNode(T node) {
    return m_nodesReady.add(node);
  }

  /**
   * Adds an edge that makes {@code from} wait for {@code to}.
   *
   * <p>When the edge already exists, it keeps the higher weight. An edge from a node to itself is
   * dropped.
   *
   * @param weight the weight of the edge, the ordinal of a {@link
   *     org.testng.TestRunner.PriorityWeight}.
   * @param from the node that waits.
   * @param to the node that has to finish first.
   * @throws IllegalStateException when the edge from {@code to} to {@code from} exists with the
   *     same weight. That is a circular dependency.
   */
  @Override
  public void addEdge(int weight, T from, T to) {
    m_edges.addEdge(weight, from, to, false);
  }

  @Override
  public void setVisualisers(Set<IExecutionVisualiser> listener) {
    visualisers = listener;
  }

  /** Adds an edge from {@code from} to each node in {@code tos}, with the same weight. */
  @Override
  public void addEdges(int weight, T from, Iterable<T> tos) {
    for (T to : tos) {
      addEdge(weight, from, to);
    }
  }

  /**
   * Returns the ready nodes that can run now.
   *
   * <p>These are the ready nodes that wait for no other node. When there is none and no node runs,
   * the graph ignores the edges with the lowest weight. Then a ready node whose edges all have that
   * weight is free too. Last, this method leaves out a node that waits for another node of the
   * result.
   */
  @Override
  public List<T> getFreeNodes() {
    // Take the ready nodes that have no outgoing edges.
    Set<T> free = new LinkedHashSet<>(m_nodesReady);
    free.removeAll(m_edges.fromNodes());

    // When every ready node waits and nothing runs, ignore the edges with the lowest weight.
    if (free.isEmpty() && m_nodesRunning.isEmpty()) {
      int lowestWeight = m_edges.getLowestEdgeWeight(m_nodesReady);
      for (T node : m_nodesReady) {
        if (m_edges.hasAllEdgesWithWeight(node, lowestWeight)) {
          free.add(node);
        }
      }
    }

    // Leave out a node that waits for another node of the result.
    List<T> finalResult = new ArrayList<>();
    for (T node : free) {
      Map<T, Integer> edges = m_edges.from(node);
      // disjoint() returns true when the two collections have no item in common.
      if (edges == null || Collections.disjoint(edges.keySet(), free)) {
        finalResult.add(node);
      }
    }

    return finalResult;
  }

  @Override
  public List<T> getUpstreamDependenciesFor(T node) {
    return dependencies(m_edges.from(node));
  }

  @Override
  public List<T> getDependenciesFor(T node) {
    return dependencies(m_edges.to(node));
  }

  private List<T> dependencies(@Nullable Map<T, Integer> dependencies) {
    return Optional.ofNullable(dependencies)
        .map(found -> new ArrayList<>(found.keySet()))
        .orElse(new ArrayList<>());
  }

  /** Sets the status of each node in {@code nodes}. */
  @Override
  public void setStatus(Collection<T> nodes, Status status) {
    for (T n : nodes) {
      setStatus(n, status);
    }
  }

  /**
   * Sets the status of {@code node}. Then it sends the new graph to each {@link
   * IExecutionVisualiser}.
   *
   * <p>When a node finishes, the graph removes its edges. First it links the nodes that waited for
   * it to the nodes that it waited for, so that the order between them stays. It skips a link when
   * the edge into the node has a higher weight than the edge out of it.
   */
  @Override
  public void setStatus(T node, Status status) {
    switch (status) {
      case RUNNING:
        m_nodesReady.remove(node);
        m_nodesRunning.add(node);
        break;
      case FINISHED:
        m_nodesReady.remove(node);
        m_nodesRunning.remove(node);
        m_nodesFinished.add(node);

        Map<T, Integer> outgoingEdges = m_edges.from(node);
        Map<T, Integer> incomingEdges = m_edges.to(node);
        if (outgoingEdges != null && incomingEdges != null) {
          // Add a virtual edge before removing the node in the middle. For example, for the
          // graph c -> b -> a, add c -> a before removing b.
          for (Map.Entry<T, Integer> out : outgoingEdges.entrySet()) {
            for (Map.Entry<T, Integer> in : incomingEdges.entrySet()) {
              // A one node cycle needs no guard here: Edges.addEdge drops a self edge by equals.
              if (in.getValue() > out.getValue()) {
                // Do not add an edge that patches up a cycle of a lower weight.
                continue;
              }

              int weight = Math.max(in.getValue(), out.getValue());
              m_edges.addEdge(weight, in.getKey(), out.getKey(), true);
            }
          }
        }

        m_edges.removeNode(node);
        break;
      case READY:
        m_nodesReady.add(node);
        m_nodesRunning.remove(node);
        break;
      default:
        throw new IllegalArgumentException("Unsupported status: " + status);
    }

    this.visualisers.forEach(visualiser -> visualiser.consumeDotDefinition(toDot()));
  }

  /** Returns the number of nodes in this graph, whatever their status. */
  @Override
  public int getNodeCount() {
    return m_nodesReady.size() + m_nodesRunning.size() + m_nodesFinished.size();
  }

  @Override
  public int getNodeCountWithStatus(Status status) {
    return getNodesWithStatus(status).size();
  }

  @Override
  public Set<T> getNodesWithStatus(Status status) {
    switch (status) {
      case READY:
        return m_nodesReady;
      case RUNNING:
        return m_nodesRunning;
      case FINISHED:
        return m_nodesFinished;
      default:
        throw new IllegalArgumentException();
    }
  }

  @Override
  public String toString() {
    return "[DynamicGraph "
        + "\n  Ready:"
        + m_nodesReady
        + "\n  Running:"
        + m_nodesRunning
        + "\n  Finished:"
        + m_nodesFinished
        + "\n  Edges:\n"
        + m_edges
        + "]";
  }

  private static <T> String dotShortName(T t) {
    String s = t.toString();
    int n2 = s.indexOf('(');
    return s.substring(0, n2).replaceAll("\\Q.\\E", "_");
  }

  /**
   * Returns this graph in the DOT format of Graphviz. Yellow marks the free nodes, green the
   * running nodes, and grey the finished nodes.
   */
  @Override
  public String toDot() {
    String FREE = "[style=filled color=yellow]";
    String RUNNING = "[style=filled color=green]";
    String FINISHED = "[style=filled color=grey]";
    StringBuilder result = new StringBuilder("digraph g {\n");
    List<T> freeNodes = getFreeNodes();
    String color;
    for (T n : m_nodesReady) {
      color = freeNodes.contains(n) ? FREE : "";
      result.append("  ").append(dotShortName(n)).append(color).append("\n");
    }
    for (T n : m_nodesRunning) {
      color = freeNodes.contains(n) ? FREE : RUNNING;
      result.append("  ").append(dotShortName(n)).append(color).append("\n");
    }
    for (T n : m_nodesFinished) {
      result.append("  ").append(dotShortName(n)).append(FINISHED).append("\n");
    }

    m_edges.appendDotEdges(result, m_nodesFinished);
    result.append("}\n");

    return result.toString();
  }

  /** Returns the outgoing edges of each node. Only tests use it. */
  Map<T, Map<T, Integer>> getEdges() {
    return m_edges.getEdges();
  }

  /** Keeps the edges between the nodes, with their weights. */
  private static class Edges<T> {
    // The edges, once by the node they come in to and once by the node they go out of. The integer
    // is the weight of the edge. The two maps must always hold the same edges, so change them only
    // through addEdge() and removeNode().
    private final Map<T, Map<T, Integer>> m_incomingEdges = new ConcurrentHashMap<>();
    private final Map<T, Map<T, Integer>> m_outgoingEdges = new ConcurrentHashMap<>();

    public void addEdge(int weight, T from, T to, boolean ignoreCycles) {
      if (from.equals(to)) {
        return;
      }

      Integer reversedEdgeWeight = findReversedEdge(from, to);
      if (reversedEdgeWeight != null && reversedEdgeWeight == weight) {
        if (!ignoreCycles) {
          throw new IllegalStateException("Circular dependency: " + from + " <-> " + to);
        } else {
          return;
        }
      }

      addEdgeToMap(m_incomingEdges, to, from, weight);
      addEdgeToMap(m_outgoingEdges, from, to, weight);
    }

    /** Returns the nodes that have outgoing edges. */
    Set<T> fromNodes() {
      return m_outgoingEdges.keySet();
    }

    @Nullable
    Map<T, Integer> from(T node) {
      Map<T, Integer> edges = m_outgoingEdges.get(node);
      return edges == null ? null : Collections.unmodifiableMap(edges);
    }

    @Nullable
    Map<T, Integer> to(T node) {
      Map<T, Integer> edges = m_incomingEdges.get(node);
      return edges == null ? null : Collections.unmodifiableMap(edges);
    }

    /**
     * Returns the weight of the edge from {@code to} to {@code from}, the reverse of the edge that
     * the caller names.
     *
     * @param from the node where the named edge starts.
     * @param to the node where the named edge ends.
     * @return the weight of the reverse edge, or {@code null} when it does not exist.
     */
    private @Nullable Integer findReversedEdge(T from, T to) {
      Map<T, Integer> edges = m_outgoingEdges.get(to);
      return edges == null ? null : edges.get(from);
    }

    /**
     * Removes a node and all its edges. This method removes each edge from both maps, so that the
     * maps stay the same.
     *
     * @param node the node to remove.
     */
    void removeNode(T node) {
      Map<T, Integer> outgoingEdges = m_outgoingEdges.remove(node);
      if (outgoingEdges != null) {
        removeEdgesFromMap(m_incomingEdges, outgoingEdges.keySet(), node);
      }

      Map<T, Integer> incomingEdges = m_incomingEdges.remove(node);
      if (incomingEdges != null) {
        removeEdgesFromMap(m_outgoingEdges, incomingEdges.keySet(), node);
      }
    }

    int getLowestEdgeWeight(Set<T> nodes) {
      if (nodes.isEmpty()) {
        return 0;
      }

      Set<T> intersection = new HashSet<>(nodes);
      intersection.retainAll(m_outgoingEdges.keySet());
      if (intersection.isEmpty()) {
        return 0;
      }

      int lowestWeight = Integer.MAX_VALUE;
      for (T node : intersection) {
        // The intersection came from this same key set, so the lookup cannot miss. Do not catch
        // the NoSuchElementException of an empty map, because that would mean the graph is broken.
        Map<T, Integer> weightMap = Objects.requireNonNull(m_outgoingEdges.get(node));
        lowestWeight = Math.min(lowestWeight, Collections.min(weightMap.values()));
      }
      return lowestWeight;
    }

    boolean hasAllEdgesWithWeight(T node, int level) {
      Map<T, Integer> weights = m_outgoingEdges.get(node);
      if (weights == null) {
        return true;
      }

      for (int weight : weights.values()) {
        if (weight != level) {
          return false;
        }
      }
      return true;
    }

    /**
     * Removes the edges between {@code node} and each node in {@code nodes} from one map. For
     * example, take these maps:
     *
     * <pre>{@code
     * m_outgoingEdges:
     *    a -> b
     *         c
     *         d
     * m_incomingEdges:
     *    b -> a
     *    c -> a
     *    d -> a
     *
     * }</pre>
     *
     * To remove node c, {@link #removeNode} calls this method on both maps. It removes the edges a
     * -> c and c -> a.
     */
    private static <T> void removeEdgesFromMap(
        Map<T, Map<T, Integer>> map, Collection<T> nodes, T node) {
      for (T k : nodes) {
        Map<T, Integer> edges = map.get(k);

        if (edges == null) {
          throw new IllegalStateException("Edge not found in map.");
        }

        edges.remove(node);
        if (edges.isEmpty()) {
          map.remove(k);
        }
      }
    }

    private static <T> void addEdgeToMap(Map<T, Map<T, Integer>> map, T n1, T n2, int weight) {
      Map<T, Integer> edges = map.computeIfAbsent(n1, k -> new ConcurrentHashMap<>());

      Integer existingWeight = edges.get(n2);
      edges.put(n2, Math.max(weight, existingWeight != null ? existingWeight : Integer.MIN_VALUE));
    }

    /** Returns the outgoing edges of each node, in maps that cannot change. Only tests use it. */
    Map<T, Map<T, Integer>> getEdges() {
      Map<T, Map<T, Integer>> edges = new HashMap<>();
      for (Map.Entry<T, Map<T, Integer>> es : m_outgoingEdges.entrySet()) {
        edges.put(es.getKey(), Collections.unmodifiableMap(es.getValue()));
      }
      return Collections.unmodifiableMap(edges);
    }

    @Override
    public String toString() {
      StringBuilder sb = new StringBuilder();
      for (Map.Entry<T, Map<T, Integer>> es : m_outgoingEdges.entrySet()) {
        sb.append("     ").append(es.getKey()).append("\n");
        for (Map.Entry<T, Integer> to : es.getValue().entrySet()) {
          sb.append("        (")
              .append(to.getValue())
              .append(") ")
              .append(to.getKey())
              .append("\n");
        }
      }
      return sb.toString();
    }

    void appendDotEdges(StringBuilder sb, Set<T> finished) {
      for (Map.Entry<T, Map<T, Integer>> es : m_outgoingEdges.entrySet()) {
        T from = es.getKey();
        for (T to : es.getValue().keySet()) {
          String dotted = finished.contains(from) ? "style=dotted" : "";
          sb.append("  ")
              .append(dotShortName(from))
              .append(" -> ")
              .append(dotShortName(to))
              .append(" [dir=back ")
              .append(dotted)
              .append("]\n");
        }
      }
    }
  }
}
