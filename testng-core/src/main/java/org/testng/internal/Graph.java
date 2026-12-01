package org.testng.internal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;
import org.testng.log4testng.Logger;

/**
 * A graph that sorts its nodes so that each node comes after its predecessors (a topological sort).
 *
 * <p>TestNG uses it to sort methods by the methods that they depend on. For a configuration method
 * that is not a {@code @BeforeGroups} or {@code @AfterGroups} method, it also uses the groups that
 * the method depends on.
 *
 * @author Cedric Beust, Aug 19, 2004
 */
public class Graph<T> {
  private final Map<T, Node<T>> m_nodes = new LinkedHashMap<>();
  private @Nullable List<T> m_strictlySortedNodes = null;
  private final Comparator<Node<T>> comparator;

  // The nodes that have no predecessor and are no predecessor. The sort does not need them, but
  // they help TestNG to tell which methods can run in parallel. The map is built once, from the
  // nodes that the graph holds at that time. A node added after that is never independent.
  private @Nullable Map<T, Node<T>> m_independentNodes = null;

  /**
   * Creates an empty graph.
   *
   * @param comparator the order of the nodes that the graph has no other rule for.
   */
  public Graph(Comparator<Node<T>> comparator) {
    this.comparator = comparator;
  }

  /**
   * Adds a node with no predecessors. It replaces the node of an equal object, and that node loses
   * its predecessors.
   *
   * @param tm the object of the node.
   */
  public void addNode(T tm) {
    log(() -> "ADDING NODE " + tm + " " + tm.hashCode());
    m_nodes.put(tm, new Node<>(tm));
    // This node is not added to the map of independent nodes. When that map is built later, it
    // starts with every node. When it is built already, this node is never independent.
  }

  /**
   * Returns the direct predecessors of {@code node}.
   *
   * @param node the object of the node.
   * @return the predecessors.
   * @throws TestNGException when the graph has no such node.
   */
  public Set<T> getPredecessors(T node) {
    Node<T> n = findNode(node);
    if (null == n) {
      throw new TestNGException("Non-existing node: " + node);
    }
    return n.getPredecessors().keySet();
  }

  /**
   * Tells if {@code object} has no predecessor and is no predecessor.
   *
   * <p>The graph lists the independent nodes once, at the first call of this method, {@link
   * #addPredecessor}, {@link #getIndependentNodes()} or {@link #topologicalSort()}. A node added
   * after that is never independent.
   *
   * @param object the object of the node.
   * @return {@code true} for an independent node.
   */
  public boolean isIndependent(T object) {
    return initializeIndependentNodes().containsKey(object);
  }

  private @Nullable Node<T> findNode(T object) {
    return m_nodes.get(object);
  }

  /**
   * Makes {@code predecessor} come before {@code tm}. Neither node is independent after that.
   *
   * @param tm the object of the node.
   * @param predecessor the object that must come first.
   * @throws TestNGException when the graph has no node for {@code tm}.
   */
  public void addPredecessor(T tm, T predecessor) {
    Node<T> node = findNode(tm);
    if (null == node) {
      throw new TestNGException("Non-existing node: " + tm);
    } else {
      node.addPredecessor(predecessor);
      // Neither node is independent any more.
      Map<T, Node<T>> independentNodes = initializeIndependentNodes();
      independentNodes.remove(predecessor);
      independentNodes.remove(tm);
      log(() -> "  REMOVED " + predecessor + " FROM INDEPENDENT OBJECTS");
    }
  }

  private Collection<Node<T>> getNodes() {
    return m_nodes.values();
  }

  /**
   * Returns the nodes that have no predecessor and are no predecessor. See {@link
   * #isIndependent(Object)} for the nodes that are left out.
   */
  public Set<T> getIndependentNodes() {
    return initializeIndependentNodes().keySet();
  }

  /**
   * Returns the nodes that are not independent, in the order that {@link #topologicalSort()} found.
   * Returns {@code null} before the sort.
   */
  public @Nullable List<T> getStrictlySortedNodes() {
    return m_strictlySortedNodes;
  }

  /**
   * Sorts the nodes that are not independent, so that each node comes after its predecessors.
   * {@link #getStrictlySortedNodes()} then returns the result.
   *
   * <p>Among the nodes that are free at a step, the comparator of the graph picks the first.
   *
   * @throws TestNGException when the nodes have a cyclic dependency. The message lists the cycle.
   */
  public void topologicalSort() {
    log("================ SORTING");
    List<T> sorted = new ArrayList<>();
    m_strictlySortedNodes = sorted;
    initializeIndependentNodes();

    //
    // Copy the nodes that are not independent, sorted with the comparator. The sort works on the
    // copies, so it can remove predecessors without changing the graph.
    //
    List<Node<T>> nodes2 =
        getNodes()
            .parallelStream()
            .filter(n -> !isIndependent(n.getObject()))
            .map(Node::clone)
            .sorted(comparator)
            .collect(Collectors.toList());

    //
    // Sort
    //
    while (!nodes2.isEmpty()) {

      //
      // Take the first node that has no predecessors left. Add it to the result, and remove it
      // from the predecessors of the other nodes.
      //
      Node<T> node = findNodeWithNoPredecessors(nodes2);
      if (null == node) {
        // Every node left has a predecessor, so there is a cycle. Find it with Tarjan's algorithm.
        List<T> cycle = new Tarjan<>(this, nodes2.get(0).getObject()).getCycle();
        StringBuilder sb = new StringBuilder();
        sb.append("The following methods have cyclic dependencies:\n");
        for (T m : cycle) {
          sb.append(m).append("\n");
        }
        throw new TestNGException(sb.toString());
      } else {
        sorted.add(node.getObject());
        removeFromNodes(nodes2, node);
      }
    }

    log("=============== DONE SORTING");
    dumpSortedNodes(sorted);
  }

  private Map<T, Node<T>> initializeIndependentNodes() {
    Map<T, Node<T>> independentNodes = m_independentNodes;
    if (null == independentNodes) {
      independentNodes =
          new ArrayList<>(m_nodes.values())
              .stream()
                  .sorted(comparator)
                  .collect(
                      Collectors.toMap(
                          Node::getObject, Function.identity(), (a, b) -> a, LinkedHashMap::new));
      m_independentNodes = independentNodes;
    }
    return independentNodes;
  }

  private void dumpSortedNodes(List<T> sorted) {
    log("====== SORTED NODES");
    for (T n : sorted) {
      log("              " + n);
    }
    log("====== END SORTED NODES");
  }

  /**
   * Removes {@code node} from {@code nodes}, and from the predecessors of the nodes that are left.
   */
  private void removeFromNodes(List<Node<T>> nodes, Node<T> node) {
    nodes.remove(node);
    nodes.parallelStream().forEach(it -> it.removePredecessor(node.getObject()));
  }

  private static void log(String s) {
    log(() -> s);
  }

  private static void log(Supplier<String> s) {
    // Call the supplier only when the message prints. Callers pass a lambda, so that the message
    // is not built when tracing is off. Calling get() before the check would build it anyway: each
    // new node would render the full signature of its method, at every log level.
    Logger logger = Logger.getLogger(Graph.class);
    if (logger.isTraceEnabled()) {
      logger.trace("[Graph] " + s.get());
    }
  }

  private @Nullable Node<T> findNodeWithNoPredecessors(List<Node<T>> nodes) {
    return nodes.parallelStream().filter(it -> !it.hasPredecessors()).findFirst().orElse(null);
  }

  /**
   * Returns all the predecessors of {@code o}, direct or not.
   *
   * @param o the object of the node.
   * @return the predecessors, the farthest first. The list is empty when the graph has no node for
   *     {@code o}.
   */
  public List<T> findPredecessors(T o) {
    // Locate the node
    Node<T> node = findNode(o);
    if (null == node) {
      // This can happen, for example when an interceptor returned a new method.
      return new ArrayList<>();
    }

    // Find all the predecessors of o with a breadth-first search. "result" holds the predecessors
    // found so far, "visited" the objects already seen, and "queue" the objects whose predecessors
    // are still to read.

    Deque<T> result = new ArrayDeque<>();
    Set<T> visited = new HashSet<>();
    Deque<T> queue = new ArrayDeque<>();
    visited.add(o);
    queue.addLast(o);

    while (!queue.isEmpty()) {
      for (T obj : getPredecessors(queue.removeFirst())) {
        if (!visited.contains(obj)) {
          visited.add(obj);
          queue.addLast(obj);
          result.addFirst(obj);
        }
      }
    }

    return new ArrayList<>(result);
  }

  @Override
  public String toString() {
    StringBuilder result = new StringBuilder("[Graph ");
    for (T node : m_nodes.keySet()) {
      result.append(findNode(node)).append(" ");
    }
    result.append("]");

    return result.toString();
  }

  /**
   * A node of the graph: an object and its direct predecessors.
   *
   * @param <T> the type of the object.
   */
  public static class Node<T> {
    private final T m_object;
    private final Map<T, T> m_predecessors = new HashMap<>();

    /**
     * Creates a node with no predecessors.
     *
     * @param tm the object of the node.
     */
    public Node(T tm) {
      m_object = tm;
    }

    @Override
    public Node<T> clone() {
      Node<T> result = new Node<>(m_object);
      for (T pred : m_predecessors.values()) {
        result.addPredecessor(pred);
      }
      return result;
    }

    /**
     * Returns the object of this node.
     *
     * @return the object.
     */
    public T getObject() {
      return m_object;
    }

    /**
     * Returns the direct predecessors, each one mapped to itself.
     *
     * @return the live map, not a copy.
     */
    public Map<T, T> getPredecessors() {
      return m_predecessors;
    }

    /**
     * Removes {@code o} from the predecessors of this node.
     *
     * @param o the predecessor to remove.
     * @return {@code true} when this node had {@code o} as a predecessor.
     */
    public boolean removePredecessor(T o) {
      boolean result = false;

      T pred = m_predecessors.get(o);
      if (null != pred) {
        result = null != m_predecessors.remove(o);
        if (result) {
          log(() -> "  REMOVED PRED " + o + " FROM NODE " + m_object);
        } else {
          log(() -> "  FAILED TO REMOVE PRED " + o + " FROM NODE " + m_object);
        }
      }

      return result;
    }

    @Override
    public String toString() {
      StringBuilder sb = new StringBuilder("[Node:" + m_object);
      sb.append("  pred:");
      for (T o : m_predecessors.values()) {
        sb.append(" ").append(o);
      }
      sb.append("]");
      return sb.toString();
    }

    /**
     * Adds a direct predecessor.
     *
     * @param tm the object that must come first.
     */
    public void addPredecessor(T tm) {
      log("  ADDING PREDECESSOR FOR " + m_object + " ==> " + tm);
      m_predecessors.put(tm, tm);
    }

    /**
     * Tells if this node has a predecessor left.
     *
     * @return {@code true} when it has one.
     */
    public boolean hasPredecessors() {
      return !m_predecessors.isEmpty();
    }
  }
}
