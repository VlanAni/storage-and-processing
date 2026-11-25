(ns clj_5.core)

(defn make-forks [n] (vec (repeatedly n #(ref 0))))

(defn- retry-limit? [^Throwable e]
  (boolean (some->> (.getMessage e) (re-find #"retry limit"))))

(defn- philosopher 
  [{:keys [forks think-ms eat-ms hold-ms rounds attempts commits failures]} id]
  (let [n     (count forks)
        left  (forks id)
        right (forks (mod (inc id) n))]
    (dotimes [_ rounds]
      (Thread/sleep (long think-ms))
      (try
        (dosync
          (swap! attempts inc)             
          (alter left inc)
          (when (pos? hold-ms) (Thread/sleep (long hold-ms)))
          (alter right inc)
          (Thread/sleep (long eat-ms)))
        (swap! commits inc)
        (catch RuntimeException e
          (if (retry-limit? e) (swap! failures inc) (throw e)))))))

(defn run-simulation
  [{:keys [n think-ms eat-ms hold-ms rounds]
    :or   {think-ms 1 eat-ms 1 hold-ms 0 rounds 10}}]
  (when (< n 2) (throw (IllegalArgumentException. "need at least 2 philosophers")))
  (let [forks    (make-forks n)
        attempts (atom 0) commits (atom 0) failures (atom 0)
        ctx      {:forks forks :think-ms think-ms :eat-ms eat-ms :hold-ms hold-ms
                  :rounds rounds :attempts attempts :commits commits :failures failures}
        t0       (System/nanoTime)
        workers  (mapv #(future (philosopher ctx %)) (range n))]
    (run! deref workers)
    {:n n
     :elapsed-ms (/ (- (System/nanoTime) t0) 1e6)
     :attempts   @attempts
     :commits    @commits
     :restarts   (- @attempts @commits)
     :failures   @failures                
     :fork-uses  (mapv deref forks)}))

(defn experiment
  [ns cfg]
  (doseq [n ns]
    (let [r (run-simulation (assoc cfg :n n))]
      (printf "n=%-3d time=%8.1f ms restarts=%-6d failures=%-3d uses=%s%n"
              n (:elapsed-ms r) (:restarts r) (:failures r) (:fork-uses r)))))

(defn -main
  [& args]
  (case (first args)
    "live-lock" (experiment [5 6 7 8] {:think-ms 10 :eat-ms 300 :hold-ms 50 :rounds 20})
    nil         (experiment [4 5 6 7] {:think-ms 5 :eat-ms 10 :rounds 20})
    (do (binding [*out* *err*]
          (println "unknown mode:" (first args) "- use: live-lock or no argument"))
        (System/exit 1)))
  (shutdown-agents))