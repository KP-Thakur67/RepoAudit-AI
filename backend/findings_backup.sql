--
-- PostgreSQL database dump
--

\restrict tFMyZrMvhO0dLq1srAKS7LftpebSZiaA1gal2nd3QJ1GHdYIDCuigHkcRG9fhiu

-- Dumped from database version 16.15
-- Dumped by pg_dump version 16.15

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: findings; Type: TABLE; Schema: public; Owner: postgres
--

CREATE TABLE public.findings (
    id uuid NOT NULL,
    scan_id uuid NOT NULL,
    category character varying(50) NOT NULL,
    subtype character varying(100),
    severity character varying(50) NOT NULL,
    confidence integer,
    file_path character varying(1024),
    line_start integer,
    line_end integer,
    title character varying(512) NOT NULL,
    description text,
    impact text,
    recommended_fix text,
    evidence_snippet text,
    detected_by character varying(100),


    fingerprint character varying(255) NOT NULL,
    created_at timestamp with time zone NOT NULL
);


ALTER TABLE public.findings OWNER TO postgres;

--
-- Data for Name: findings; Type: TABLE DATA; Schema: public; Owner: postgres
--

COPY public.findings (id, scan_id, category, subtype, severity, confidence, file_path, line_start, line_end, title, description, impact, recommended_fix, evidence_snippet, detected_by, fingerprint, created_at) FROM stdin;
\.


--
-- Name: findings findings_pkey; Type: CONSTRAINT; Schema: public; Owner: postgres
--

ALTER TABLE ONLY public.findings
    ADD CONSTRAINT findings_pkey PRIMARY KEY (id);


--
-- Name: idx_findings_fingerprint; Type: INDEX; Schema: public; Owner: postgres
--

CREATE INDEX idx_findings_fingerprint ON public.findings USING btree (fingerprint);


--
-- Name: idx_findings_scan_id; Type: INDEX; Schema: public; Owner: postgres
--

CREATE INDEX idx_findings_scan_id ON public.findings USING btree (scan_id);


--
-- Name: idx_findings_severity; Type: INDEX; Schema: public; Owner: postgres
--

CREATE INDEX idx_findings_severity ON public.findings USING btree (severity);


--
-- Name: findings fk_findings_scan; Type: FK CONSTRAINT; Schema: public; Owner: postgres
--

ALTER TABLE ONLY public.findings
    ADD CONSTRAINT fk_findings_scan FOREIGN KEY (scan_id) REFERENCES public.scans(id) ON DELETE CASCADE;


--
-- PostgreSQL database dump complete
--

\unrestrict tFMyZrMvhO0dLq1srAKS7LftpebSZiaA1gal2nd3QJ1GHdYIDCuigHkcRG9fhiu

