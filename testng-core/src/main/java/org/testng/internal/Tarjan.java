package org.testng.internal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Finds the nodes of a cycle in a graph of dependencies, with the Tarjan algorithm for strongly
 * connected components. In such a component, each node depends on each other node, direct or not. A
 * component with a cycle holds more than one node, or one node that depends on itself. It can hold
 * more than one cycle.
 *
 * <p>The search starts at one node and follows the predecessors of each node.
 *
 * @param <T> the type of the nodes.
 * @author cbeust
 */
public class Tarjan<T> {
  int m_index = 0;
  private final ArrayDeque<T> stack;
  Map<T, Integer> visitedNodes = new HashMap<>();
  Map<T, Integer> m_lowlinks = new HashMap<>();
  private List<T> m_cycle = new ArrayList<>();

  /**
   * Runs the search.
   *
   * @param graph the graph.
   * @param start the node to start from.
   */
  public Tarjan(Graph<T> graph, T start) {
    stack = new ArrayDeque<>();
    run(graph, start);
  }

  /** {@link #run} gives each node a lowlink before it asks for the lowlink of that node. */
  private int lowlinkOf(T node) {
    return Objects.requireNonNull(m_lowlinks.get(node), "no lowlink recorded for the node");
  }

  private void run(Graph<T> graph, T start) {
    visitedNodes.put(start, m_index);
    m_lowlinks.put(start, m_index);
    m_index++;
    stack.push(start);

    for (T predecessor : graph.getPredecessors(start)) {
      if (!visitedNodes.containsKey(predecessor)) {
        run(graph, predecessor);
        int min = Math.min(lowlinkOf(start), lowlinkOf(predecessor));
        m_lowlinks.put(start, min);
      } else if (stack.contains(predecessor)) {
        int min = Math.min(lowlinkOf(start), Objects.requireNonNull(visitedNodes.get(predecessor)));
        m_lowlinks.put(start, min);
      }
    }

    if (Objects.equals(m_lowlinks.get(start), visitedNodes.get(start))) {
      List<T> component = new ArrayList<>();
      T n;
      do {
        n = stack.pop();
        component.add(n);
      } while (!n.equals(start));
      // A node that is alone in its component is not a cycle, unless it depends on itself. Keep
      // the first component with a cycle that the search completes, so that a node that only
      // depends on it does not replace it.
      boolean isCycle = component.size() > 1 || graph.getPredecessors(start).contains(start);
      if (isCycle && m_cycle.isEmpty()) {
        m_cycle = component;
      }
    }
  }

  /**
   * Returns the first component with a cycle that the search completes. The component can hold more
   * than one cycle. It can hold the start node, or only nodes that the start node depends on,
   * direct or not.
   *
   * @return the nodes of the component, or an empty list when the search finds no cycle.
   */
  public List<T> getCycle() {
    return m_cycle;
  }
}
