(ns clj_6.core-test
  (:require [clojure.test :refer :all]
            [clj_6.core :as c6]))

(defn- left [route-map from to] @(:tickets (get-in route-map [:forward from to])))

(defn- tickets-of [desc] @(:tickets desc))

(deftest lower-price-wins-over-fewer-transfers
  (let [m (-> c6/empty-map
              (c6/route "A" "C" 500 5)
              (c6/route "A" "B" 100 5)
              (c6/route "B" "C" 100 5))
        p (c6/cheapest-path (:forward m) tickets-of "A" "C")]
    (is (= 200 (:price p)))
    (is (= '("B" "C") (:path p)))))

(deftest sold-out-leg-is-skipped
  (let [m (-> c6/empty-map
              (c6/route "A" "C" 10 0)           
              (c6/route "A" "B" 100 5)
              (c6/route "B" "C" 100 5))]
    (is (= '("B" "C") (:path (c6/cheapest-path (:forward m) tickets-of "A" "C"))))))

(deftest same-point-and-unreachable
  (let [m (c6/route c6/empty-map "A" "B" 10 1)]
    (is (= {:path '() :price 0} (c6/book-tickets m "A" "A")))
    (is (:error (c6/book-tickets m "B" "A")))
    (is (:error (c6/book-tickets m "A" "Nowhere")))))

(deftest booking-decrements-every-leg-or-nothing
  (let [m (-> c6/empty-map (c6/route "A" "B" 10 3) (c6/route "B" "C" 10 1))
        r (c6/book-tickets m "A" "C")]
    (is (= {:price 20 :path '("B" "C")} r))
    (is (= [2 0] [(left m "A" "B") (left m "B" "C")]))
    (is (:error (c6/book-tickets m "A" "C")))
    (is (= 2 (left m "A" "B")))))

(deftest concurrent-booking-is-atomic-and-never-oversells
  (c6/reset-counters!)
  (let [m  (-> c6/empty-map (c6/route "A" "B" 10 30) (c6/route "B" "C" 10 12))
        rs (doall (map deref (doall (repeatedly 40 #(future (c6/book-tickets m "A" "C"))))))
        ok (count (remove :error rs))]
    (is (= 12 ok))
    (is (= 18 (left m "A" "B")))
    (is (= 0 (left m "B" "C")))
    (testing "restart monitoring is consistent"
      (is (= 40 @c6/commit-cnt))
      (is (>= @c6/transact-cnt @c6/commit-cnt))
      (is (= (c6/restarts-cnt) (- @c6/transact-cnt 40))))))