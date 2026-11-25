(ns clj_5.core-test
  (:require [clojure.test :refer :all]
            [clj_5.core :as d]))

(deftest every-fork-used-exactly-twice-per-round
  (doseq [n [4 5]]
    (let [r (d/run-simulation {:n n :think-ms 1 :eat-ms 1 :rounds 5})]
      (is (= (repeat n 10) (:fork-uses r)) (str "n=" n))
      (is (= (* n 5) (:commits r)))
      (is (zero? (:failures r))))))

(deftest metrics-are-consistent
  (let [r (d/run-simulation {:n 3 :think-ms 0 :eat-ms 2 :rounds 5})]
    (is (>= (:attempts r) (:commits r)))
    (is (= (:restarts r) (- (:attempts r) (:commits r))))
    (is (pos? (:elapsed-ms r)))))

(deftest contention-causes-restarts
  (let [r (d/run-simulation {:n 5 :think-ms 0 :eat-ms 20 :hold-ms 20 :rounds 3})]
    (is (pos? (:restarts r)))))

(deftest rejects-invalid-config
  (is (thrown? IllegalArgumentException (d/run-simulation {:n 1}))))